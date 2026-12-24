package main

import (
	"bufio"
	"context"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"os"
	"os/signal"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/amnezia-vpn/amneziawg-go/v3/conn"
	"github.com/amnezia-vpn/amneziawg-go/v3/device"
	"github.com/amnezia-vpn/amneziawg-go/v3/tun"
	"golang.org/x/sys/unix"
)

type androidTun struct {
	file   *os.File
	mtu    int
	events chan tun.Event
	once   sync.Once
}

func newAndroidTun(fd int, mtu int) (*androidTun, error) {
	if err := unix.SetNonblock(fd, true); err != nil {
		return nil, fmt.Errorf("setnonblock: %w", err)
	}
	t := &androidTun{
		file:   os.NewFile(uintptr(fd), "/dev/tun"),
		mtu:    mtu,
		events: make(chan tun.Event, 4),
	}
	t.events <- tun.EventUp
	return t, nil
}

func (t *androidTun) File() *os.File           { return t.file }
func (t *androidTun) MTU() (int, error)        { return t.mtu, nil }
func (t *androidTun) Name() (string, error)    { return "crimson-tun0", nil }
func (t *androidTun) Events() <-chan tun.Event { return t.events }
func (t *androidTun) BatchSize() int           { return 1 }

func (t *androidTun) Read(bufs [][]byte, sizes []int, offset int) (int, error) {
	n, err := t.file.Read(bufs[0][offset:])
	if err != nil {
		return 0, err
	}
	sizes[0] = n
	return 1, nil
}

func (t *androidTun) Write(bufs [][]byte, offset int) (int, error) {
	for i, b := range bufs {
		if _, err := t.file.Write(b[offset:]); err != nil {
			return i, err
		}
	}
	return len(bufs), nil
}

func (t *androidTun) Close() error {
	var err error
	t.once.Do(func() {
		close(t.events)
		err = t.file.Close()
	})
	return err
}

func recvTunFD(ctx context.Context, sockPath string) (int, error) {
	addr, err := net.ResolveUnixAddr("unix", sockPath)
	if err != nil {
		return -1, fmt.Errorf("resolve unix: %w", err)
	}
	ln, err := net.ListenUnix("unix", addr)
	if err != nil {
		return -1, fmt.Errorf("listen unix: %w", err)
	}
	defer ln.Close()
	stopLn := context.AfterFunc(ctx, func() { _ = ln.Close() })
	defer stopLn()
	_ = ln.SetDeadline(time.Now().Add(20 * time.Second))

	uc, err := ln.AcceptUnix()
	if err != nil {
		return -1, fmt.Errorf("accept unix: %w", err)
	}
	defer uc.Close()
	stopConn := context.AfterFunc(ctx, func() { _ = uc.Close() })
	defer stopConn()
	_ = uc.SetReadDeadline(time.Now().Add(5 * time.Second))

	buf := make([]byte, 4)
	oob := make([]byte, unix.CmsgSpace(4))
	_, oobn, _, _, err := uc.ReadMsgUnix(buf, oob)
	if err != nil {
		return -1, fmt.Errorf("readmsg unix: %w", err)
	}
	scms, err := unix.ParseSocketControlMessage(oob[:oobn])
	if err != nil || len(scms) == 0 {
		return -1, fmt.Errorf("parse cmsg: %v", err)
	}
	fds, err := unix.ParseUnixRights(&scms[0])
	if err != nil || len(fds) == 0 {
		return -1, fmt.Errorf("parse rights: %v", err)
	}
	for _, extra := range fds[1:] {
		_ = unix.Close(extra)
	}
	_ = uc.SetWriteDeadline(time.Now().Add(2 * time.Second))
	if _, err := uc.Write([]byte{1}); err != nil {
		_ = unix.Close(fds[0])
		return -1, fmt.Errorf("ack write: %w", err)
	}
	return fds[0], nil
}

func parseStats(ipc string) (rx uint64, tx uint64, hs int64) {
	sc := bufio.NewScanner(strings.NewReader(ipc))
	for sc.Scan() {
		line := sc.Text()
		if v, ok := strings.CutPrefix(line, "rx_bytes="); ok {
			if n, err := strconv.ParseUint(v, 10, 64); err == nil {
				rx += n
			}
		} else if v, ok := strings.CutPrefix(line, "tx_bytes="); ok {
			if n, err := strconv.ParseUint(v, 10, 64); err == nil {
				tx += n
			}
		} else if v, ok := strings.CutPrefix(line, "last_handshake_time_sec="); ok {
			if n, err := strconv.ParseInt(v, 10, 64); err == nil && n > hs {
				hs = n
			}
		}
	}
	return rx, tx, hs
}

func main() {
	sockPath := flag.String("tun-fd-sock", "", "abstract unix socket path for TUN fd")
	mtu := flag.Int("mtu", 1280, "TUN MTU")
	verbose := flag.Bool("verbose", false, "verbose amneziawg-go logs")
	flag.Parse()

	log.SetOutput(os.Stdout)
	log.SetFlags(0)

	if *sockPath == "" {
		fmt.Println("AWG_ERR missing -tun-fd-sock")
		os.Exit(2)
	}

	rawConf, err := io.ReadAll(os.Stdin)
	if err != nil {
		fmt.Printf("AWG_ERR read config: %v\n", err)
		os.Exit(2)
	}
	uapiConf := strings.TrimSpace(string(rawConf)) + "\n"

	ctx, cancel := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer cancel()

	fmt.Println("AWG_LISTEN")
	fd, err := recvTunFD(ctx, *sockPath)
	if err != nil {
		fmt.Printf("AWG_ERR recv tun fd: %v\n", err)
		os.Exit(1)
	}

	tdev, err := newAndroidTun(fd, *mtu)
	if err != nil {
		_ = unix.Close(fd)
		fmt.Printf("AWG_ERR tun init: %v\n", err)
		os.Exit(1)
	}

	level := device.LogLevelError
	if *verbose {
		level = device.LogLevelVerbose
	}
	logger := device.NewLogger(level, "[AWG] ")
	dev := device.NewDevice(tdev, conn.NewDefaultBind(), logger)
	defer dev.Close()

	if err := dev.IpcSet(uapiConf); err != nil {
		fmt.Printf("AWG_ERR ipc set: %v\n", err)
		os.Exit(1)
	}
	if err := dev.Up(); err != nil {
		fmt.Printf("AWG_ERR up: %v\n", err)
		os.Exit(1)
	}

	fmt.Println("AWG_READY")

	// Battery-friendly 2s stats interval; emits only when traffic changes or once per 10s idle
	ticker := time.NewTicker(2 * time.Second)
	defer ticker.Stop()

	var lastRx, lastTx uint64
	idleTicks := 0

	for {
		select {
		case <-ctx.Done():
			return
		case <-dev.Wait():
			return
		case <-ticker.C:
			if ipcOut, err := dev.IpcGet(); err == nil {
				rx, tx, hs := parseStats(ipcOut)
				if rx != lastRx || tx != lastTx || idleTicks >= 5 {
					fmt.Printf("AWG_STAT rx=%d tx=%d hs=%d\n", rx, tx, hs)
					lastRx = rx
					lastTx = tx
					idleTicks = 0
				} else {
					idleTicks++
				}
			}
		}
	}
}
