import Foundation
import Network
import NolaggyApplication
import os

/// Traduz o caminho observado pelo iOS em invalidações de sessão. O primeiro
/// snapshot apenas fixa a referência; ele nunca cancela uma medição recém-iniciada.
/// Só encerra quando a troca se mantém por `confirmationDelay`: sob carga o iOS
/// publica variações passageiras sem a pessoa ter mudado de rede.
public struct NWPathMonitorNetworkPathObserver: NetworkPathObserver {
    static let confirmationDelay: TimeInterval = 2
    private static let logger = Logger(subsystem: "com.lagcheck.app", category: "network-path")

    public init() {}

    public func pathChanges() -> AsyncStream<Void> {
        AsyncStream { continuation in
            let monitor = NWPathMonitor()
            let queue = DispatchQueue(label: "com.nolaggy.pilot.network-path")
            let detector = NetworkPathChangeDetector()
            let pending = PendingConfirmation()

            monitor.pathUpdateHandler = { path in
                let snapshot = NetworkPathSnapshot(path: path)
                guard detector.register(snapshot) else {
                    pending.cancel()
                    return
                }
                pending.schedule(on: queue, after: Self.confirmationDelay) {
                    Self.logger.notice("troca de rede: \(snapshot.summary, privacy: .public)")
                    continuation.yield()
                    continuation.finish()
                }
            }
            continuation.onTermination = { @Sendable _ in
                pending.cancel()
                monitor.cancel()
            }
            monitor.start(queue: queue)
        }
    }
}

private final class PendingConfirmation: @unchecked Sendable {
    private let lock = NSLock()
    private var item: DispatchWorkItem?

    /// Mantém o prazo já em andamento: atualizações repetidas não o adiam.
    func schedule(on queue: DispatchQueue, after delay: TimeInterval, _ work: @escaping @Sendable () -> Void) {
        lock.withLock {
            guard item == nil else { return }
            let next = DispatchWorkItem(block: work)
            item = next
            queue.asyncAfter(deadline: .now() + delay, execute: next)
        }
    }

    func cancel() {
        lock.withLock {
            item?.cancel()
            item = nil
        }
    }
}

/// O que identifica a rede em uso. Custo, modo de dados reduzidos e interfaces
/// de apoio (como o celular ajudando o Wi-Fi) não trocam a rede e ficam fora.
struct NetworkPathSnapshot: Equatable, Sendable {
    enum Interface: String, Sendable { case wifi, cellular, wiredEthernet, other }

    let isConnected: Bool
    let primaryInterface: Interface?
    let ipv4Gateways: Set<String>

    init(isConnected: Bool, primaryInterface: Interface?, ipv4Gateways: Set<String> = []) {
        self.isConnected = isConnected
        self.primaryInterface = primaryInterface
        self.ipv4Gateways = ipv4Gateways
    }

    init(path: NWPath) {
        isConnected = path.status == .satisfied
        // `availableInterfaces` vem em ordem de preferência; a primeira é a rota.
        primaryInterface = path.availableInterfaces.first.map { interface in
            switch interface.type {
            case .wifi: .wifi
            case .cellular: .cellular
            case .wiredEthernet: .wiredEthernet
            default: .other
            }
        }
        ipv4Gateways = Set(path.gateways.compactMap { endpoint in
            guard case let .hostPort(host, _) = endpoint, case let .ipv4(address) = host else { return nil }
            return "\(address)"
        })
    }

    /// Sem endereços: vai para o registro do aparelho.
    var summary: String { "conectado=\(isConnected) interface=\(primaryInterface?.rawValue ?? "nenhuma")" }

    func isDifferentNetwork(from other: NetworkPathSnapshot) -> Bool {
        if isConnected != other.isConnected { return true }
        if primaryInterface != other.primaryInterface { return true }
        // Gateway ausente em uma das leituras não é troca.
        return !ipv4Gateways.isEmpty && !other.ipv4Gateways.isEmpty && ipv4Gateways.isDisjoint(with: other.ipv4Gateways)
    }
}

final class NetworkPathChangeDetector: @unchecked Sendable {
    private let lock = NSLock()
    private var baseline: NetworkPathSnapshot?

    /// Retorna `true` enquanto o caminho for de outra rede que o caminho-base.
    func register(_ snapshot: NetworkPathSnapshot) -> Bool {
        lock.withLock {
            guard let baseline else {
                baseline = snapshot
                return false
            }
            return snapshot.isDifferentNetwork(from: baseline)
        }
    }
}
