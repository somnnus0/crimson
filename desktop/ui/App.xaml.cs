using System.Threading;
using System.Windows;

namespace CrimsonDesktop;

public partial class App : System.Windows.Application
{
    private static Mutex? _singleInstance;

    protected override void OnStartup(StartupEventArgs e)
    {
        bool createdNew;
        _singleInstance = new Mutex(true, "Local\\CRIMSON_DESKTOP_SINGLE_INSTANCE_V1", out createdNew);
        if (!createdNew)
        {
            Shutdown();
            return;
        }
        base.OnStartup(e);
        var win = new MainWindow();
        MainWindow = win;
        win.Show();
    }

    protected override void OnExit(ExitEventArgs e)
    {
        _singleInstance?.ReleaseMutex();
        _singleInstance?.Dispose();
        base.OnExit(e);
    }
}
