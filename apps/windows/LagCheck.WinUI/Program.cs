using System;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.Windows.AppLifecycle;
using LagCheck.WinUI.Protocol;

namespace LagCheck.WinUI;

public static class Program
{
    private const string InstanceKey = "LagCheck.WinUI.SingleInstance";

    [STAThread]
    public static int Main(string[] args)
    {
        WinRT.ComWrappersSupport.InitializeComWrappers();

        if (DecideRedirection(args))
        {
            return 0;
        }

        Application.Start(_ =>
        {
            var context = new DispatcherQueueSynchronizationContext(DispatcherQueue.GetForCurrentThread());
            SynchronizationContext.SetSynchronizationContext(context);
            _ = new App();
        });

        return 0;
    }

    private static bool DecideRedirection(string[] args)
    {
        try
        {
            var activatedArgs = AppInstance.GetCurrent().GetActivatedEventArgs();
            var keyInstance = AppInstance.FindOrRegisterForKey(InstanceKey);
            if (keyInstance.IsCurrent)
            {
                return false;
            }

            // Envia args de protocolo (`lagcheck://vs?...`) via pipe local e redireciona a ativação AppLifecycle.
            SingleInstanceActivationRelay.TryForwardArgsToRunningInstance(args);

            using var done = new ManualResetEventSlim(false);
            _ = Task.Run(async () =>
            {
                try
                {
                    await keyInstance.RedirectActivationToAsync(activatedArgs);
                }
                catch
                {
                    // Melhor esforço no redirecionamento da instância secundária.
                }
                finally
                {
                    done.Set();
                }
            });
            done.Wait(TimeSpan.FromSeconds(5));
            return true;
        }
        catch
        {
            return false;
        }
    }
}
