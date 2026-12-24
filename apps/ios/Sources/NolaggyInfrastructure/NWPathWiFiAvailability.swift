import Network
import NolaggyApplication

/// Consulta pontual usada antes de cada fase do Deep Check para identificar a interface de rede ativa.
/// O observador contínuo continua sendo responsável por cancelar uma sessão quando o caminho muda.
public struct NWPathWiFiAvailability: WiFiAvailability {
    public init() {}

    public func currentInterface() async -> NetworkInterfaceType {
        let monitor = NWPathMonitor()
        let queue = DispatchQueue(label: "com.nolaggy.pilot.interface-availability")
        return await withTaskCancellationHandler(operation: {
            await withCheckedContinuation { continuation in
                monitor.pathUpdateHandler = { path in
                    let result: NetworkInterfaceType
                    if path.status == .satisfied {
                        // Wi-Fi que gasta franquia (roteado do celular ou Modo de Poucos Dados) vale como
                        // dados móveis: pede consentimento e usa o teto menor (Decisão 186).
                        if path.usesInterfaceType(.wifi) && !path.isExpensive && !path.isConstrained {
                            result = .wifi
                        } else if path.usesInterfaceType(.wifi) || path.usesInterfaceType(.cellular) {
                            result = .cellular
                        } else {
                            result = .other
                        }
                    } else {
                        result = .none
                    }
                    continuation.resume(returning: result)
                    monitor.cancel()
                }
                monitor.start(queue: queue)
            }
        }, onCancel: {
            monitor.cancel()
        })
    }

    /// Wi-Fi que o sistema trata como rede com franquia: o consentimento explica isso em vez de falar em dados móveis.
    public func isLimitedWiFi() async -> Bool {
        let monitor = NWPathMonitor()
        return await withCheckedContinuation { continuation in
            monitor.pathUpdateHandler = { path in
                monitor.pathUpdateHandler = nil
                monitor.cancel()
                continuation.resume(returning: path.usesInterfaceType(.wifi) && (path.isExpensive || path.isConstrained))
            }
            monitor.start(queue: DispatchQueue(label: "com.nolaggy.pilot.limited-wifi"))
        }
    }

    public func isWiFiAvailable() async -> Bool {
        await currentInterface() == .wifi
    }

    public func isCellularAvailable() async -> Bool {
        await currentInterface() == .cellular
    }
}
