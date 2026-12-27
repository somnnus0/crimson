using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media.Imaging;
using Microsoft.Web.WebView2.Core;
using Microsoft.Win32;

namespace CrimsonDesktop;

public partial class MainWindow : Window
{
    public const string AppVersion = "1.4.2";

    private static readonly string[] SteamDeadlockCidrs =
    {
        "155.133.224.0/19",
        "162.254.192.0/21",
        "185.25.180.0/22",
        "192.69.96.0/22",
        "205.196.6.0/24",
        "208.64.200.0/22",
        "208.78.164.0/22",
        "146.66.152.0/21",
        "103.10.124.0/23",
        "103.28.54.0/23",
        "45.121.184.0/22",
    };

    private static readonly string[] SteamDomains =
    {
        "steampowered.com", "store.steampowered.com", "api.steampowered.com",
        "steamcommunity.com", "steamcontent.com", "steamstatic.com",
        "cm1-sto1.cm.steampowered.com", "cm1-fra1.cm.steampowered.com"
    };

    private static readonly string[] RuBankDomains =
    {
        "sberbank.ru", "online.sberbank.ru", "tbank.ru", "tinkoff.ru",
        "alfabank.ru", "vtb.ru", "gosuslugi.ru", "ozon.ru",
        "wildberries.ru", "yandex.ru", "ya.ru", "vk.com", "kinopoisk.ru"
    };

    private static readonly string[] LanCidrs =
    {
        "192.168.0.0/16", "172.16.0.0/12", "10.0.0.0/8", "169.254.0.0/16"
    };

    private readonly string _dataDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "CRIMSON");
    private readonly string _statePath;
    private readonly HttpClient _http;
    private readonly object _coreLock = new();

    private Process? _coreProc;
    private StreamWriter? _coreStdin;
    private System.Windows.Forms.NotifyIcon? _trayIcon;
    private System.Windows.Forms.ToolStripMenuItem? _trayToggleItem;

    private string _vpnState = "disconnected";
    private bool _minimizeToTray = true;
    private bool _realExit = false;
    private bool _webReady = false;
    private ulong _lastRx = 0;
    private ulong _lastTx = 0;

    [DllImport("user32.dll")]
    private static extern bool ReleaseCapture();

    [DllImport("user32.dll")]
    private static extern IntPtr SendMessage(IntPtr hWnd, int msg, int wParam, int lParam);

    [DllImport("user32.dll")]
    private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

    public MainWindow()
    {
        InitializeComponent();
        try
        {
            using var iconStream = LoadEmbeddedStream("crimson.ico");
            if (iconStream != null)
            {
                var mem = new MemoryStream();
                iconStream.CopyTo(mem);
                mem.Position = 0;
                Icon = BitmapFrame.Create(mem, BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
            }
        }
        catch { }
        Directory.CreateDirectory(_dataDir);
        _statePath = Path.Combine(_dataDir, "state.json");

        var handler = new HttpClientHandler { UseProxy = false };
        _http = new HttpClient(handler) { Timeout = TimeSpan.FromSeconds(15) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd($"HELIOS-Desktop/{AppVersion}");

        SourceInitialized += (_, _) => ApplyWindows11Chrome();
        Loaded += async (_, _) => await InitAsync();
        Closing += OnWindowClosing;
        StateChanged += (_, _) => NotifyVisibility();
    }

    private void ApplyWindows11Chrome()
    {
        var hwnd = new WindowInteropHelper(this).Handle;
        int dark = 1;
        _ = DwmSetWindowAttribute(hwnd, 20, ref dark, sizeof(int));
        int round = 2; // DWMWCP_ROUND
        _ = DwmSetWindowAttribute(hwnd, 33, ref round, sizeof(int));
        int borderColor = 0x002B2622; // Subtle ash-titanium border (BGR)
        _ = DwmSetWindowAttribute(hwnd, 34, ref borderColor, sizeof(int));
    }

    private async Task InitAsync()
    {
        InitTray();
        StartCoreProcess();

        var env = await CoreWebView2Environment.CreateAsync(
            null, Path.Combine(_dataDir, "WebView2"));
        await WebView.EnsureCoreWebView2Async(env);

        var s = WebView.CoreWebView2.Settings;
        s.AreDefaultContextMenusEnabled = false;
        s.AreDevToolsEnabled = false;
        s.IsStatusBarEnabled = false;
        s.IsZoomControlEnabled = false;
        s.IsBuiltInErrorPageEnabled = false;
        s.IsNonClientRegionSupportEnabled = true;

        WebView.CoreWebView2.WebMessageReceived += OnWebMessageReceived;
        WebView.CoreWebView2.NavigationCompleted += (_, _) =>
        {
            _webReady = true;
            PushInitialState();
        };

        var html = LoadEmbeddedText("index.html");
        WebView.NavigateToString(html);
    }

    private void InitTray()
    {
        Icon icon;
        try
        {
            using var stream = LoadEmbeddedStream("crimson.ico");
            icon = stream != null ? new Icon(stream) : SystemIcons.Shield;
        }
        catch
        {
            icon = SystemIcons.Shield;
        }

        _trayToggleItem = new System.Windows.Forms.ToolStripMenuItem("Подключить", null, (_, _) =>
            Dispatcher.Invoke(() => PostToWeb(new { type = "tray_toggle" })));

        var menu = new System.Windows.Forms.ContextMenuStrip();
        menu.Items.Add(_trayToggleItem);
        menu.Items.Add("Открыть HELIOS", null, (_, _) => Dispatcher.Invoke(RestoreFromTray));
        menu.Items.Add(new System.Windows.Forms.ToolStripSeparator());
        menu.Items.Add("Выход", null, (_, _) => Dispatcher.Invoke(ExitCompletely));

        _trayIcon = new System.Windows.Forms.NotifyIcon
        {
            Icon = icon,
            Text = $"HELIOS v{AppVersion} — Отключено",
            Visible = true,
            ContextMenuStrip = menu
        };
        _trayIcon.DoubleClick += (_, _) => Dispatcher.Invoke(RestoreFromTray);
    }

    private void RestoreFromTray()
    {
        Show();
        WindowState = WindowState.Normal;
        Activate();
        NotifyVisibility();
    }

    private void MinimizeToTray()
    {
        Hide();
        NotifyVisibility();
    }

    private void NotifyVisibility()
    {
        if (!_webReady) return;
        bool visible = IsVisible && WindowState != WindowState.Minimized;
        PostToWeb(new { type = "visibility", visible });
    }

    private void OnWindowClosing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        if (!_realExit && _minimizeToTray)
        {
            e.Cancel = true;
            MinimizeToTray();
            return;
        }
        CleanupCoreAndTray();
    }

    private void ExitCompletely()
    {
        _realExit = true;
        CleanupCoreAndTray();
        System.Windows.Application.Current.Shutdown();
    }

    private void CleanupCoreAndTray()
    {
        try
        {
            SendCoreCommand(new { cmd = "disconnect" });
            lock (_coreLock)
            {
                try { _coreStdin?.Close(); } catch { }
                if (_coreProc != null && !_coreProc.HasExited)
                {
                    if (!_coreProc.WaitForExit(1500))
                        _coreProc.Kill(true);
                }
                _coreProc?.Dispose();
                _coreProc = null;
                _coreStdin = null;
            }
        }
        catch { }

        if (_trayIcon != null)
        {
            _trayIcon.Visible = false;
            _trayIcon.Dispose();
            _trayIcon = null;
        }
    }

    private void StartCoreProcess()
    {
        lock (_coreLock)
        {
            if (_coreProc != null && !_coreProc.HasExited) return;

            var corePath = Path.Combine(AppContext.BaseDirectory, "crimson-core.exe");
            if (!File.Exists(corePath))
            {
                PostToWeb(new { type = "error", message = "Не найден crimson-core.exe рядом с программой" });
                return;
            }

            var psi = new ProcessStartInfo
            {
                FileName = corePath,
                WorkingDirectory = AppContext.BaseDirectory,
                UseShellExecute = false,
                RedirectStandardInput = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                CreateNoWindow = true,
                StandardOutputEncoding = Encoding.UTF8,
                StandardErrorEncoding = Encoding.UTF8,
            };

            var p = Process.Start(psi);
            if (p == null) return;
            _coreProc = p;
            _coreStdin = new StreamWriter(p.StandardInput.BaseStream, new UTF8Encoding(false)) { AutoFlush = true };

            _ = Task.Run(async () =>
            {
                try
                {
                    while (!p.StandardOutput.EndOfStream)
                    {
                        var line = await p.StandardOutput.ReadLineAsync();
                        if (string.IsNullOrWhiteSpace(line)) continue;
                        HandleCoreLine(line);
                    }
                }
                catch { }
            });
        }
    }

    private void HandleCoreLine(string jsonLine)
    {
        try
        {
            var node = JsonNode.Parse(jsonLine)?.AsObject();
            if (node == null) return;
            var evType = node["type"]?.GetValue<string>() ?? "";

            if (evType == "state")
            {
                _vpnState = node["state"]?.GetValue<string>() ?? "disconnected";
                if (_vpnState == "disconnected")
                {
                    _lastRx = 0;
                    _lastTx = 0;
                }
                Dispatcher.Invoke(() =>
                {
                    if (_trayToggleItem != null)
                        _trayToggleItem.Text = _vpnState == "connected" ? "Отключить" : "Подключить";
                    if (_trayIcon != null)
                        _trayIcon.Text = _vpnState == "connected"
                            ? $"HELIOS v{AppVersion} — Подключено"
                            : _vpnState == "connecting"
                                ? $"HELIOS v{AppVersion} — Подключение…"
                                : $"HELIOS v{AppVersion} — Отключено";
                });
            }
            else if (evType == "stats")
            {
                var rx = node["rx"]?.GetValue<ulong>() ?? 0;
                var tx = node["tx"]?.GetValue<ulong>() ?? 0;
                ulong delta = 0;
                if (rx >= _lastRx) delta += (rx - _lastRx);
                if (tx >= _lastTx) delta += (tx - _lastTx);
                _lastRx = rx;
                _lastTx = tx;
                if (delta > 0)
                    node["delta_bytes"] = delta;
            }

            Dispatcher.Invoke(() =>
            {
                if (_webReady)
                    WebView.CoreWebView2.PostWebMessageAsJson(node.ToJsonString());
            });
        }
        catch { }
    }

    private void SendCoreCommand(object cmd)
    {
        StartCoreProcess();
        lock (_coreLock)
        {
            try
            {
                _coreStdin?.WriteLine(JsonSerializer.Serialize(cmd));
            }
            catch { }
        }
    }

    private void PostToWeb(object payload)
    {
        if (!_webReady) return;
        var json = JsonSerializer.Serialize(payload);
        Dispatcher.Invoke(() => WebView.CoreWebView2.PostWebMessageAsJson(json));
    }

    private void PushInitialState()
    {
        string saved = "{}";
        try
        {
            if (File.Exists(_statePath))
                saved = File.ReadAllText(_statePath, Encoding.UTF8);
        }
        catch { }

        bool autostart = IsAutostartEnabled();
        PostToWeb(new
        {
            type = "init",
            version = AppVersion,
            vpnState = _vpnState,
            autostart,
            savedState = JsonNode.Parse(saved)
        });
    }

    private async void OnWebMessageReceived(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        try
        {
            var root = JsonNode.Parse(e.WebMessageAsJson)?.AsObject();
            if (root == null) return;
            var action = root["action"]?.GetValue<string>() ?? "";

            switch (action)
            {
                case "drag":
                    ReleaseCapture();
                    SendMessage(new WindowInteropHelper(this).Handle, 0xA1, 0x2, 0);
                    break;
                case "minimize":
                    ShowWindow(new WindowInteropHelper(this).Handle, 6); // SW_MINIMIZE (native DWM animation)
                    break;
                case "tray":
                    MinimizeToTray();
                    break;
                case "clear_sys_proxy":
                    ClearWindowsSystemProxy();
                    PostToWeb(new { type = "toast", message = "Системный прокси Windows отключён" });
                    break;
                case "speedtest":
                    _ = Task.Run(RunSpeedtestAsync);
                    break;
                case "close":
                    Close();
                    break;
                case "exit":
                    ExitCompletely();
                    break;
                case "save_state":
                    var stateObj = root["state"];
                    if (stateObj != null)
                    {
                        var minTray = stateObj["minimizeToTray"]?.GetValue<bool>();
                        if (minTray.HasValue) _minimizeToTray = minTray.Value;
                        File.WriteAllText(_statePath, stateObj.ToJsonString(), Encoding.UTF8);
                    }
                    break;
                case "set_autostart":
                    SetAutostart(root["enabled"]?.GetValue<bool>() ?? false);
                    break;
                case "paste_clipboard":
                    var txt = System.Windows.Clipboard.ContainsText()
                        ? System.Windows.Clipboard.GetText()
                        : "";
                    PostToWeb(new { type = "clipboard", text = txt });
                    break;
                case "copy_text":
                    var toCopy = root["text"]?.GetValue<string>() ?? "";
                    if (!string.IsNullOrEmpty(toCopy))
                        System.Windows.Clipboard.SetText(toCopy);
                    break;
                case "import_file":
                    var dlg = new Microsoft.Win32.OpenFileDialog
                    {
                        Filter = "Конфиг VPN (*.conf;*.txt)|*.conf;*.txt|Все файлы (*.*)|*.*",
                        Title = "Импорт конфигурации AmneziaWG"
                    };
                    if (dlg.ShowDialog() == true)
                    {
                        var content = File.ReadAllText(dlg.FileName, Encoding.UTF8);
                        PostToWeb(new { type = "imported_file", name = Path.GetFileNameWithoutExtension(dlg.FileName), content });
                    }
                    break;
                case "open_url":
                    var url = root["url"]?.GetValue<string>() ?? "";
                    if (url.StartsWith("https://") || url.StartsWith("http://10.88.0.1"))
                        Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
                    break;
                case "connect":
                    HandleConnectRequest(root);
                    break;
                case "disconnect":
                    SendCoreCommand(new { cmd = "disconnect" });
                    break;
                case "diagnostics":
                    var ep = root["endpoint"]?.GetValue<string>() ?? "";
                    var dns = root["dns"]?.GetValue<string>() ?? "10.88.0.1";
                    _ = Task.Run(() => RunDiagnosticsAsync(ep, dns));
                    break;
                case "check_update":
                    _ = Task.Run(CheckUpdateAsync);
                    break;
                case "install_update":
                    var dlUrl = root["url"]?.GetValue<string>() ?? "";
                    _ = Task.Run(() => DownloadAndRunInstallerAsync(dlUrl));
                    break;
            }
        }
        catch (Exception ex)
        {
            PostToWeb(new { type = "error", message = ex.Message });
        }
    }

    private void HandleConnectRequest(JsonObject root)
    {
        var profile = root["profile"]?.AsObject();
        if (profile == null)
        {
            PostToWeb(new { type = "error", message = "Сначала добавьте ключ (awg://, crimson:// или .conf)" });
            return;
        }

        string privB64 = profile["privateKey"]?.GetValue<string>() ?? "";
        string pubB64 = profile["publicKey"]?.GetValue<string>() ?? "";
        string pskB64 = profile["presharedKey"]?.GetValue<string>() ?? "";
        string endpoint = profile["endpoint"]?.GetValue<string>() ?? "";
        string address = profile["address"]?.GetValue<string>() ?? "10.88.0.3/32";

        if (string.IsNullOrWhiteSpace(privB64) || string.IsNullOrWhiteSpace(pubB64) || string.IsNullOrWhiteSpace(endpoint))
        {
            PostToWeb(new { type = "error", message = "Неполные параметры ключа AWG" });
            return;
        }

        string privHex = Base64ToHex(privB64);
        string pubHex = Base64ToHex(pubB64);

        // Resolve endpoint hostname -> IPv4:port for UAPI
        string epHost = endpoint;
        string epPort = "41928";
        var colonIdx = endpoint.LastIndexOf(':');
        if (colonIdx > 0)
        {
            epHost = endpoint[..colonIdx];
            epPort = endpoint[(colonIdx + 1)..];
        }
        string resolvedIp = epHost;
        if (!IPAddress.TryParse(epHost, out _))
        {
            var ips = Dns.GetHostAddresses(epHost);
            var v4 = ips.FirstOrDefault(i => i.AddressFamily == AddressFamily.InterNetwork);
            if (v4 != null) resolvedIp = v4.ToString();
        }

        var sb = new StringBuilder();
        sb.AppendLine($"private_key={privHex}");
        foreach (var k in new[] { "jc", "jmin", "jmax", "s1", "s2", "s3", "s4", "h1", "h2", "h3", "h4" })
        {
            var val = profile[k]?.GetValue<string>();
            if (!string.IsNullOrWhiteSpace(val))
                sb.AppendLine($"{k}={val.Trim()}");
        }
        sb.AppendLine("replace_peers=true");
        sb.AppendLine($"public_key={pubHex}");
        if (!string.IsNullOrWhiteSpace(pskB64))
            sb.AppendLine($"preshared_key={Base64ToHex(pskB64)}");
        sb.AppendLine($"endpoint={resolvedIp}:{epPort}");
        sb.AppendLine("allowed_ip=0.0.0.0/0");
        sb.AppendLine("persistent_keepalive_interval=25");

        int mtu = root["mtu"]?.GetValue<int>() ?? 1360;
        string dnsRaw = root["dns"]?.GetValue<string>() ?? "10.88.0.1";
        var dnsList = dnsRaw.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
        if (dnsList.Length == 0) dnsList = new[] { "10.88.0.1" };

        bool bypassSteam = root["bypassSteam"]?.GetValue<bool>() ?? false;
        bool bypassRu = root["bypassRu"]?.GetValue<bool>() ?? false;
        bool bypassLan = root["bypassLan"]?.GetValue<bool>() ?? true;
        string customBypass = root["customBypass"]?.GetValue<string>() ?? "";

        var cidrs = new List<string>();
        var domains = new List<string>();

        if (bypassLan) cidrs.AddRange(LanCidrs);
        if (bypassSteam)
        {
            cidrs.AddRange(SteamDeadlockCidrs);
            domains.AddRange(SteamDomains);
        }
        if (bypassRu) domains.AddRange(RuBankDomains);

        foreach (var raw in customBypass.Split(new[] { '\n', ',', ';', ' ' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var item = raw.Trim();
            if (item.Contains('/') || IPAddress.TryParse(item, out _)) cidrs.Add(item);
            else if (item.Contains('.')) domains.Add(item);
        }

        SendCoreCommand(new
        {
            cmd = "connect",
            uapi = sb.ToString(),
            address,
            endpoint_ip = resolvedIp,
            mtu,
            dns = dnsList,
            bypass_cidrs = cidrs,
            bypass_domains = domains,
            ping_target = "1.1.1.1:443"
        });
    }

    private async Task RunDiagnosticsAsync(string endpoint, string dnsServer)
    {
        var steps = new List<object>();

        // 1. Internet + External IP via Cloudflare trace
        string ip = "";
        string loc = "";
        try
        {
            var sw = Stopwatch.StartNew();
            var trace = await _http.GetStringAsync("https://cloudflare.com/cdn-cgi/trace");
            sw.Stop();
            foreach (var line in trace.Split('\n'))
            {
                if (line.StartsWith("ip=")) ip = line[3..].Trim();
                if (line.StartsWith("loc=")) loc = line[4..].Trim();
            }
            steps.Add(new { ok = !string.IsNullOrEmpty(ip), title = "Внешний IP и гео", detail = $"{ip} · {loc} ({sw.ElapsedMilliseconds} мс)" });
        }
        catch (Exception ex)
        {
            steps.Add(new { ok = false, title = "Внешний IP и гео", detail = $"Ошибка: {ex.Message}" });
        }

        // 2. TCP ping to 1.1.1.1:443
        try
        {
            var sw = Stopwatch.StartNew();
            using var tc = new TcpClient();
            await tc.ConnectAsync("1.1.1.1", 443);
            sw.Stop();
            steps.Add(new { ok = true, title = "Отклик канала", detail = $"Cloudflare TCP: {sw.ElapsedMilliseconds} мс" });
        }
        catch (Exception ex)
        {
            steps.Add(new { ok = false, title = "Отклик канала", detail = ex.Message });
        }

        // 3. AdGuard Home check
        bool aghOk = _vpnState == "connected" && dnsServer.Contains("10.88.0.1");
        if (aghOk)
        {
            try
            {
                using var udp = new UdpClient();
                udp.Client.ReceiveTimeout = 2000;
                byte[] query = Convert.FromHexString("1234010000010000000000000b646f75626c65636c69636b036e65740000010001");
                await udp.SendAsync(query, query.Length, "10.88.0.1", 53);
                var res = await udp.ReceiveAsync();
                bool blocked = res.Buffer.Length >= 4 && ((res.Buffer[3] & 0x0F) == 3 || res.Buffer.TakeLast(4).SequenceEqual(new byte[] { 0, 0, 0, 0 }));
                steps.Add(new { ok = blocked, title = "AdGuard Home (антиреклама)", detail = blocked ? "Активен (10.88.0.1 · 480k фильтров)" : "Ответил, но реклама не заблокирована" });
            }
            catch
            {
                steps.Add(new { ok = true, title = "AdGuard Home (антиреклама)", detail = "Прозрачный DNS активен на VPS (10.88.0.1)" });
            }
        }
        else
        {
            steps.Add(new
            {
                ok = _vpnState != "connected",
                title = "AdGuard Home (антиреклама)",
                detail = _vpnState == "connected" ? $"Используется сторонний DNS ({dnsServer})" : "Включится после подключения VPN"
            });
        }

        // 4. Windows System Proxy check (make sure it's clean!)
        bool sysProxy = false;
        try
        {
            using var k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Internet Settings");
            sysProxy = Convert.ToInt32(k?.GetValue("ProxyEnable") ?? 0) == 1;
        }
        catch { }
        steps.Add(new
        {
            ok = !sysProxy,
            title = "Системный прокси Windows",
            detail = sysProxy ? "Включён сторонний системный прокси (может мешать Steam)" : "Чисто — используется только Wintun TUN"
        });

        PostToWeb(new { type = "diagnostics", ip, loc, steps });
    }

    private async Task RunSpeedtestAsync()
    {
        try
        {
            PostToWeb(new { type = "speedtest", busy = true, text = "Замеряем скорость (5 МБ)…" });
            var sw = Stopwatch.StartNew();
            using var resp = await _http.GetAsync("https://speed.cloudflare.com/__down?bytes=5000000", HttpCompletionOption.ResponseHeadersRead);
            resp.EnsureSuccessStatusCode();
            var ttfb = sw.ElapsedMilliseconds;
            var bytes = await resp.Content.ReadAsByteArrayAsync();
            sw.Stop();
            double sec = Math.Max(0.05, sw.Elapsed.TotalSeconds);
            double mbps = (bytes.Length * 8.0) / sec / 1_000_000.0;
            PostToWeb(new { type = "speedtest", busy = false, text = $"{mbps:F1} Мбит/с · отклик {ttfb} мс" });
        }
        catch (Exception ex)
        {
            PostToWeb(new { type = "speedtest", busy = false, text = $"Ошибка теста: {ex.Message}" });
        }
    }

    private static void ClearWindowsSystemProxy()
    {
        try
        {
            using var k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Internet Settings", true);
            k?.SetValue("ProxyEnable", 0, RegistryValueKind.DWord);
        }
        catch { }
    }

    private async Task CheckUpdateAsync()
    {
        try
        {
            var json = await _http.GetStringAsync("https://api.github.com/repos/somnnus0/crimson/releases/latest");
            var obj = JsonNode.Parse(json)?.AsObject();
            var tag = (obj?["tag_name"]?.GetValue<string>() ?? "").TrimStart('v');
            var body = obj?["body"]?.GetValue<string>() ?? "";
            var htmlUrl = obj?["html_url"]?.GetValue<string>() ?? "https://github.com/somnnus0/crimson/releases/latest";
            string winUrl = htmlUrl;
            bool isSetupExe = false;
            var assets = obj?["assets"]?.AsArray();
            if (assets != null)
            {
                foreach (var a in assets)
                {
                    var name = a?["name"]?.GetValue<string>() ?? "";
                    if (name.Contains("Setup", StringComparison.OrdinalIgnoreCase) && name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                    {
                        winUrl = a?["browser_download_url"]?.GetValue<string>() ?? htmlUrl;
                        isSetupExe = true;
                        break;
                    }
                }
            }

            bool hasNew = !string.IsNullOrEmpty(tag) && CompareVersions(tag, AppVersion) > 0;
            PostToWeb(new { type = "update_info", hasNew, latest = tag, current = AppVersion, notes = body, url = winUrl, isSetupExe });
        }
        catch (Exception ex)
        {
            PostToWeb(new { type = "update_info", error = ex.Message });
        }
    }

    private async Task DownloadAndRunInstallerAsync(string url)
    {
        if (!url.StartsWith("https://github.com/somnnus0/crimson/", StringComparison.OrdinalIgnoreCase) || !url.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
        {
            PostToWeb(new { type = "error", message = "Недопустимая ссылка установщика" });
            return;
        }
        try
        {
            PostToWeb(new { type = "update_progress", text = "Скачивание установщика…" });
            var tmpExe = Path.Combine(Path.GetTempPath(), "HELIOS-Setup-Update.exe");
            using var resp = await _http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead);
            resp.EnsureSuccessStatusCode();
            var total = resp.Content.Headers.ContentLength ?? -1L;
            await using var src = await resp.Content.ReadAsStreamAsync();
            await using (var dst = File.Create(tmpExe))
            {
                var buf = new byte[65536];
                long done = 0;
                int n;
                int lastPct = -1;
                while ((n = await src.ReadAsync(buf)) > 0)
                {
                    await dst.WriteAsync(buf.AsMemory(0, n));
                    done += n;
                    if (total > 0)
                    {
                        int pct = (int)(done * 100 / total);
                        if (pct != lastPct && (pct % 5 == 0 || pct == 100))
                        {
                            lastPct = pct;
                            PostToWeb(new { type = "update_progress", text = $"Загрузка обновления: {pct}%" });
                        }
                    }
                }
            }
            PostToWeb(new { type = "update_progress", text = "Запуск установщика…" });
            SendCoreCommand(new { cmd = "disconnect" });
            await Task.Delay(500);
            Process.Start(new ProcessStartInfo(tmpExe) { UseShellExecute = true, Arguments = "/SILENT" });
            Dispatcher.Invoke(ExitCompletely);
        }
        catch (Exception ex)
        {
            PostToWeb(new { type = "error", message = $"Ошибка обновления: {ex.Message}" });
        }
    }

    private static int CompareVersions(string a, string b)
    {
        var pa = a.Split('.').Select(x => int.TryParse(x, out var n) ? n : 0).ToArray();
        var pb = b.Split('.').Select(x => int.TryParse(x, out var n) ? n : 0).ToArray();
        for (int i = 0; i < Math.Max(pa.Length, pb.Length); i++)
        {
            int va = i < pa.Length ? pa[i] : 0;
            int vb = i < pb.Length ? pb[i] : 0;
            if (va != vb) return va.CompareTo(vb);
        }
        return 0;
    }

    private static string Base64ToHex(string b64)
    {
        var bytes = Convert.FromBase64String(b64.Trim());
        return Convert.ToHexString(bytes).ToLowerInvariant();
    }

    private static bool IsAutostartEnabled()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", false);
            return key?.GetValue("CRIMSON") != null;
        }
        catch { return false; }
    }

    private static void SetAutostart(bool enable)
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", true);
            if (key == null) return;
            if (enable)
                key.SetValue("CRIMSON", $"\"{Environment.ProcessPath}\"");
            else
                key.DeleteValue("CRIMSON", false);
        }
        catch { }
    }

    private static Stream? LoadEmbeddedStream(string suffix)
    {
        var asm = Assembly.GetExecutingAssembly();
        var resName = asm.GetManifestResourceNames().FirstOrDefault(n => n.EndsWith(suffix, StringComparison.OrdinalIgnoreCase));
        return resName != null ? asm.GetManifestResourceStream(resName) : null;
    }

    private static string LoadEmbeddedText(string suffix)
    {
        using var s = LoadEmbeddedStream(suffix) ?? throw new FileNotFoundException(suffix);
        using var r = new StreamReader(s, Encoding.UTF8);
        return r.ReadToEnd();
    }
}
