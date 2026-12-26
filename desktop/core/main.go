//go:build windows

package main

import (
	"bufio"
	"context"
	"encoding/json"
	"fmt"
	"net"
	"net/netip"
	"os"
	"os/signal"
	"runtime/debug"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/amnezia-vpn/amneziawg-go/v3/conn"
	"github.com/amnezia-vpn/amneziawg-go/v3/device"
	"github.com/amnezia-vpn/amneziawg-go/v3/tun"
	"golang.org/x/sys/windows"
	"golang.zx2c4.com/wireguard/windows/tunnel/winipcfg"
)

const adapterName = "CRIMSON"

var (
	modDnsapi             = windows.NewLazySystemDLL("dnsapi.dll")
	procDnsFlushResolver  = modDnsapi.NewProc("DnsFlushResolverCache")
	stdoutMu              sync.Mutex
)

func flushDnsCache() {
	_, _, _ = procDnsFlushResolver.Call()
}

type Command struct {
	Cmd           string   `json:"cmd"`
	Uapi          string   `json:"uapi,omitempty"`
	Address       string   `json:"address,omitempty"`
	EndpointIP    string   `json:"endpoint_ip,omitempty"`
	MTU           int      `json:"mtu,omitempty"`
	DNS           []string `json:"dns,omitempty"`
	BypassCIDRs   []string `json:"bypass_cidrs,omitempty"`
	BypassDomains []string `json:"bypass_domains,omitempty"`
	TunnelCIDRs   []string `json:"tunnel_cidrs,omitempty"`
	PingTarget    string   `json:"ping_target,omitempty"`
}

type Event struct {
	Type    string `json:"type"`
	State   string `json:"state,omitempty"`
	Message string `json:"message,omitempty"`
	Since   int64  `json:"since,omitempty"`
	Rx      uint64 `json:"rx,omitempty"`
	Tx      uint64 `json:"tx,omitempty"`
	DownBps uint64 `json:"down_bps,omitempty"`
	UpBps   uint64 `json:"up_bps,omitempty"`
	PingMs  int    `json:"ping_ms,omitempty"`
	Hs      int64  `json:"hs,omitempty"`
}

func emit(ev Event) {
	stdoutMu.Lock()
	defer stdoutMu.Unlock()
	b, _ := json.Marshal(ev)
	_, _ = os.Stdout.Write(append(b, '\n'))
}

func emitLog(msg string) {
	emit(Event{Type: "log", Message: msg})
}

type routeRec struct {
	luid    winipcfg.LUID
	dest    netip.Prefix
	nextHop netip.Addr
}

type activeTunnel struct {
	dev        *device.Device
	tunLuid    winipcfg.LUID
	physRoutes []routeRec
	stopCh     chan struct{}
	since      int64
	pingTarget string
}

var (
	tunnelMu sync.Mutex
	current  *activeTunnel
)

func findPhysicalDefaultRoute(exclude winipcfg.LUID) (winipcfg.LUID, netip.Addr, error) {
	rows, err := winipcfg.GetIPForwardTable2(windows.AF_INET)
	if err != nil {
		return 0, netip.Addr{}, fmt.Errorf("GetIPForwardTable2: %w", err)
	}
	var bestLuid winipcfg.LUID
	var bestHop netip.Addr
	bestMetric := ^uint32(0)
	found := false

	for _, r := range rows {
		if r.InterfaceLUID == exclude {
			continue
		}
		pfx := r.DestinationPrefix.Prefix()
		if !pfx.IsValid() || pfx.Bits() != 0 {
			continue
		}
		hop := r.NextHop.Addr()
		if !hop.IsValid() || !hop.Is4() || hop.IsUnspecified() {
			continue
		}
		metric := r.Metric
		if iface, err := r.InterfaceLUID.IPInterface(windows.AF_INET); err == nil {
			metric += iface.Metric
		}
		if !found || metric < bestMetric {
			bestMetric = metric
			bestLuid = r.InterfaceLUID
			bestHop = hop
			found = true
		}
	}
	if !found {
		return 0, netip.Addr{}, fmt.Errorf("не найден активный сетевой шлюз (проверьте интернет)")
	}
	return bestLuid, bestHop, nil
}

func resolveEndpointIP(raw string) (netip.Addr, error) {
	host := strings.TrimSpace(raw)
	if h, _, err := net.SplitHostPort(host); err == nil {
		host = h
	}
	if addr, err := netip.ParseAddr(host); err == nil && addr.Is4() {
		return addr, nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), 4*time.Second)
	defer cancel()
	ips, err := net.DefaultResolver.LookupIP(ctx, "ip4", host)
	if err != nil || len(ips) == 0 {
		return netip.Addr{}, fmt.Errorf("не удалось разрешить адрес %s: %v", host, err)
	}
	addr, ok := netip.AddrFromSlice(ips[0].To4())
	if !ok {
		return netip.Addr{}, fmt.Errorf("некорректный IPv4 для %s", host)
	}
	return addr, nil
}

func resolveDomainsParallel(domains []string) []netip.Prefix {
	if len(domains) == 0 {
		return nil
	}
	seen := make(map[netip.Addr]struct{})
	var mu sync.Mutex
	var wg sync.WaitGroup
	sem := make(chan struct{}, 8)

	for _, d := range domains {
		dom := strings.TrimSpace(d)
		if dom == "" {
			continue
		}
		if pfx, err := netip.ParsePrefix(dom); err == nil && pfx.Addr().Is4() {
			mu.Lock()
			seen[pfx.Addr()] = struct{}{}
			mu.Unlock()
			continue
		}
		if addr, err := netip.ParseAddr(dom); err == nil && addr.Is4() {
			mu.Lock()
			seen[addr] = struct{}{}
			mu.Unlock()
			continue
		}
		wg.Add(1)
		go func(host string) {
			defer wg.Done()
			sem <- struct{}{}
			defer func() { <-sem }()
			ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
			defer cancel()
			ips, err := net.DefaultResolver.LookupIP(ctx, "ip4", host)
			if err != nil {
				return
			}
			mu.Lock()
			for _, ip := range ips {
				if v4 := ip.To4(); v4 != nil {
					if a, ok := netip.AddrFromSlice(v4); ok {
						seen[a] = struct{}{}
					}
				}
			}
			mu.Unlock()
		}(dom)
	}
	wg.Wait()

	out := make([]netip.Prefix, 0, len(seen))
	for addr := range seen {
		out = append(out, netip.PrefixFrom(addr, 32))
	}
	return out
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

func probePingMs(target string) int {
	if target == "" {
		target = "1.1.1.1:443"
	}
	start := time.Now()
	d := net.Dialer{Timeout: 2200 * time.Millisecond}
	c, err := d.Dial("tcp", target)
	if err != nil {
		return -1
	}
	_ = c.Close()
	ms := int(time.Since(start).Milliseconds())
	if ms < 1 {
		ms = 1
	}
	return ms
}

func disconnectLocked() {
	if current == nil {
		return
	}
	t := current
	current = nil
	close(t.stopCh)

	for _, r := range t.physRoutes {
		_ = r.luid.DeleteRoute(r.dest, r.nextHop)
	}
	if t.dev != nil {
		t.dev.Close()
	}
	flushDnsCache()
	emitLog("Туннель отключён, маршруты и DNS-кэш очищены")
	emit(Event{Type: "state", State: "disconnected"})
}

func connectCmd(cmd Command) {
	tunnelMu.Lock()
	disconnectLocked()
	tunnelMu.Unlock()

	emit(Event{Type: "state", State: "connecting"})
	mtu := cmd.MTU
	if mtu < 1200 || mtu > 1500 {
		mtu = 1360
	}

	// 1. Resolve endpoint & bypass domains BEFORE adding tunnel routes
	epIP, err := resolveEndpointIP(cmd.EndpointIP)
	if err != nil {
		emit(Event{Type: "error", Message: err.Error()})
		emit(Event{Type: "state", State: "disconnected"})
		return
	}

	physLuid, physHop, err := findPhysicalDefaultRoute(0)
	if err != nil {
		emit(Event{Type: "error", Message: err.Error()})
		emit(Event{Type: "state", State: "disconnected"})
		return
	}
	emitLog(fmt.Sprintf("Шлюз: %s · сервер: %s · MTU %d", physHop.String(), epIP.String(), mtu))

	domainPrefixes := resolveDomainsParallel(cmd.BypassDomains)
	if len(domainPrefixes) > 0 {
		emitLog(fmt.Sprintf("Раздельный обход: +%d IP по доменам", len(domainPrefixes)))
	}

	// 2. Create Wintun adapter
	tdev, err := tun.CreateTUN(adapterName, mtu)
	if err != nil {
		emit(Event{Type: "error", Message: fmt.Sprintf("Wintun ошибка (нужны права администратора): %v", err)})
		emit(Event{Type: "state", State: "disconnected"})
		return
	}
	nativeTun, ok := tdev.(*tun.NativeTun)
	if !ok {
		_ = tdev.Close()
		emit(Event{Type: "error", Message: "Неподдерживаемый тип TUN-адаптера"})
		emit(Event{Type: "state", State: "disconnected"})
		return
	}
	tunLuid := winipcfg.LUID(nativeTun.LUID())

	cleanupOnFail := func(errMsg string, dev *device.Device, added []routeRec) {
		for _, r := range added {
			_ = r.luid.DeleteRoute(r.dest, r.nextHop)
		}
		if dev != nil {
			dev.Close()
		} else {
			_ = tdev.Close()
		}
		flushDnsCache()
		emit(Event{Type: "error", Message: errMsg})
		emit(Event{Type: "state", State: "disconnected"})
	}

	// 3. Configure IP address on CRIMSON adapter
	addrStr := strings.TrimSpace(cmd.Address)
	if addrStr == "" {
		addrStr = "10.88.0.3/32"
	}
	if !strings.Contains(addrStr, "/") {
		addrStr += "/32"
	}
	ipPrefix, err := netip.ParsePrefix(addrStr)
	if err != nil {
		cleanupOnFail(fmt.Sprintf("Некорректный IP профиля (%s): %v", addrStr, err), nil, nil)
		return
	}
	if err := tunLuid.SetIPAddressesForFamily(windows.AF_INET, []netip.Prefix{ipPrefix}); err != nil {
		cleanupOnFail(fmt.Sprintf("SetIPAddresses: %v", err), nil, nil)
		return
	}

	// 4. Configure Interface Metric & MTU
	if iface, err := tunLuid.IPInterface(windows.AF_INET); err == nil {
		iface.UseAutomaticMetric = false
		iface.Metric = 5
		iface.NLMTU = uint32(mtu)
		_ = iface.Set()
	}

	// 5. Configure DNS servers on CRIMSON adapter
	var dnsAddrs []netip.Addr
	for _, s := range cmd.DNS {
		if a, err := netip.ParseAddr(strings.TrimSpace(s)); err == nil && a.Is4() {
			dnsAddrs = append(dnsAddrs, a)
		}
	}
	if len(dnsAddrs) == 0 {
		dnsAddrs = []netip.Addr{netip.MustParseAddr("10.88.0.1")}
	}
	if err := tunLuid.SetDNS(windows.AF_INET, dnsAddrs, nil); err != nil {
		emitLog(fmt.Sprintf("Предупреждение SetDNS: %v", err))
	}

	// 6. Start AmneziaWG device
	logger := device.NewLogger(device.LogLevelError, "[AWG] ")
	dev := device.NewDevice(tdev, conn.NewDefaultBind(), logger)
	uapiConf := strings.TrimSpace(cmd.Uapi) + "\n"
	if err := dev.IpcSet(uapiConf); err != nil {
		cleanupOnFail(fmt.Sprintf("Ошибка конфигурации AWG: %v", err), dev, nil)
		return
	}
	if err := dev.Up(); err != nil {
		cleanupOnFail(fmt.Sprintf("Ошибка запуска AWG: %v", err), dev, nil)
		return
	}

	// 7. Add physical host route for VPS endpoint + bypass CIDRs (Steam/Deadlock/LAN/RU)
	var addedPhys []routeRec
	addPhys := func(pfx netip.Prefix) {
		if err := physLuid.AddRoute(pfx, physHop, 5); err == nil {
			addedPhys = append(addedPhys, routeRec{luid: physLuid, dest: pfx, nextHop: physHop})
		}
	}
	addPhys(netip.PrefixFrom(epIP, 32))

	for _, c := range cmd.BypassCIDRs {
		c = strings.TrimSpace(c)
		if c == "" {
			continue
		}
		if !strings.Contains(c, "/") {
			c += "/32"
		}
		if pfx, err := netip.ParsePrefix(c); err == nil && pfx.Addr().Is4() {
			addPhys(pfx)
		}
	}
	for _, pfx := range domainPrefixes {
		addPhys(pfx)
	}

	// 8. Add tunnel routes on CRIMSON adapter (0.0.0.0/1 + 128.0.0.0/1 + DNS/tunnel subnets)
	unspec := netip.IPv4Unspecified()
	for _, d := range dnsAddrs {
		_ = tunLuid.AddRoute(netip.PrefixFrom(d, 32), unspec, 5)
	}
	for _, tc := range cmd.TunnelCIDRs {
		if pfx, err := netip.ParsePrefix(strings.TrimSpace(tc)); err == nil && pfx.Addr().Is4() {
			_ = tunLuid.AddRoute(pfx, unspec, 5)
		}
	}
	// Ensure 10.88.0.0/24 (AdGuard UI + OTA) always routes into tunnel even if 10.0.0.0/8 is bypassed
	_ = tunLuid.AddRoute(netip.MustParsePrefix("10.88.0.0/24"), unspec, 5)

	if err := tunLuid.AddRoute(netip.MustParsePrefix("0.0.0.0/1"), unspec, 5); err != nil {
		cleanupOnFail(fmt.Sprintf("AddRoute 0.0.0.0/1: %v", err), dev, addedPhys)
		return
	}
	if err := tunLuid.AddRoute(netip.MustParsePrefix("128.0.0.0/1"), unspec, 5); err != nil {
		cleanupOnFail(fmt.Sprintf("AddRoute 128.0.0.0/1: %v", err), dev, addedPhys)
		return
	}

	flushDnsCache()

	since := time.Now().UnixMilli()
	pingTarget := cmd.PingTarget
	if pingTarget == "" {
		pingTarget = "1.1.1.1:443"
	}
	t := &activeTunnel{
		dev:        dev,
		tunLuid:    tunLuid,
		physRoutes: addedPhys,
		stopCh:     make(chan struct{}),
		since:      since,
		pingTarget: pingTarget,
	}

	tunnelMu.Lock()
	current = t
	tunnelMu.Unlock()

	emitLog(fmt.Sprintf("Подключено (Wintun · обходных маршрутов: %d)", len(addedPhys)))
	emit(Event{Type: "state", State: "connected", Since: since})

	// 9. Stats + periodic ping loop
	go func(at *activeTunnel) {
		ticker := time.NewTicker(1 * time.Second)
		defer ticker.Stop()
		var lastRx, lastTx uint64
		tick := 0
		lastPing := probePingMs(at.pingTarget)

		for {
			select {
			case <-at.stopCh:
				return
			case <-at.dev.Wait():
				tunnelMu.Lock()
				if current == at {
					disconnectLocked()
				}
				tunnelMu.Unlock()
				return
			case <-ticker.C:
				ipcOut, err := at.dev.IpcGet()
				if err != nil {
					continue
				}
				rx, tx, hs := parseStats(ipcOut)
				var downBps, upBps uint64
				if rx >= lastRx {
					downBps = rx - lastRx
				}
				if tx >= lastTx {
					upBps = tx - lastTx
				}
				lastRx, lastTx = rx, tx
				if tick%6 == 0 {
					go func() {
						p := probePingMs(at.pingTarget)
						if p > 0 {
							lastPing = p
						}
					}()
				}
				tick++
				emit(Event{
					Type:    "stats",
					Rx:      rx,
					Tx:      tx,
					DownBps: downBps,
					UpBps:   upBps,
					PingMs:  lastPing,
					Hs:      hs,
				})
			}
		}
	}(t)
}

func main() {
	debug.SetGCPercent(150)
	sigCh := make(chan os.Signal, 2)
	signal.Notify(sigCh, syscall.SIGINT, syscall.SIGTERM)

	go func() {
		<-sigCh
		tunnelMu.Lock()
		disconnectLocked()
		tunnelMu.Unlock()
		os.Exit(0)
	}()

	emit(Event{Type: "ready", Message: "CRIMSON Core v1.3.0"})

	sc := bufio.NewScanner(os.Stdin)
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	for sc.Scan() {
		line := strings.TrimSpace(sc.Text())
		if line == "" {
			continue
		}
		var cmd Command
		if err := json.Unmarshal([]byte(line), &cmd); err != nil {
			emit(Event{Type: "error", Message: "invalid command JSON"})
			continue
		}
		switch cmd.Cmd {
		case "connect":
			go connectCmd(cmd)
		case "disconnect":
			tunnelMu.Lock()
			disconnectLocked()
			tunnelMu.Unlock()
		case "ping":
			go func(tgt string) {
				ms := probePingMs(tgt)
				emit(Event{Type: "ping", PingMs: ms})
			}(cmd.PingTarget)
		}
	}

	// Stdin closed (parent UI exited) -> always clean up routes & Wintun adapter!
	tunnelMu.Lock()
	disconnectLocked()
	tunnelMu.Unlock()
}
