import SwiftUI

/// Uma região do seletor. Sem `group`, é um destaque no topo (a sugerida).
public struct RegionPickerOption: Identifiable, Equatable, Sendable {
    public let id: String
    public let label: String
    public let group: String?

    public init(id: String, label: String, group: String? = nil) {
        self.id = id
        self.label = label
        self.group = group
    }
}

/// Seletor de servidor em dois níveis, com o mapa de medição no topo: continentes, e a tela desliza para as cidades.
/// O mapa aproxima o continente aberto e desenha a rota até a cidade escolhida.
public struct RegionPicker: View {
    private let title: String
    private let options: [RegionPickerOption]
    private let selectedID: String?
    private let map: RouteMapController
    private let mapView: RouteMeasurementMapView
    private let select: (String) -> Void
    @State private var openGroup: String?
    @State private var chosenID: String?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Tempo para o mapa mostrar a rota antes de o seletor fechar.
    private static let confirmDelay: Duration = .milliseconds(900)

    public init(
        title: String,
        options: [RegionPickerOption],
        selectedID: String?,
        map: RouteMapController,
        mapView: RouteMeasurementMapView,
        select: @escaping (String) -> Void
    ) {
        self.title = title
        self.options = options
        self.selectedID = selectedID
        self.map = map
        self.mapView = mapView
        self.select = select
        _openGroup = State(initialValue: options.first { $0.id == selectedID }?.group)
    }

    private var groups: [(name: String, options: [RegionPickerOption])] {
        var result: [(name: String, options: [RegionPickerOption])] = []
        for option in options {
            guard let name = option.group else { continue }
            if let index = result.firstIndex(where: { $0.name == name }) {
                result[index].options.append(option)
            } else {
                result.append((name, [option]))
            }
        }
        return result
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: NLSpacing.space4) {
            Text(verbatim: title)
                .font(NLTypography.headline)
                .foregroundStyle(NLColor.textPrimary)
            mapView
                .frame(height: 210)
            ZStack(alignment: .top) {
                if let open = groups.first(where: { $0.name == openGroup }) {
                    cityList(open.name, open.options)
                        .transition(.move(edge: .trailing))
                } else {
                    continentList
                        .transition(.move(edge: .leading))
                }
            }
            .frame(maxHeight: .infinity, alignment: .top)
            .clipped()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
        .padding(.top, NLSpacing.space8)
        .onAppear {
            if let open = groups.first(where: { $0.name == openGroup }) {
                map.focus(open.options.map(\.id))
                if let selectedID { map.selectRegion(selectedID) }
            } else {
                map.clearSelection()
                map.focus([])
            }
        }
    }

    private var continentList: some View {
        ScrollView {
            VStack(spacing: NLSpacing.space2) {
                ForEach(options.filter { $0.group == nil }) { option in
                    row(option.label, identifier: "region-choice-\(option.id)", highlighted: true,
                        selected: option.id == selectedID, symbol: nil) { select(option.id) }
                }
                ForEach(groups, id: \.name) { group in
                    row(group.name, identifier: "region-group-\(group.name)", highlighted: false,
                        selected: group.options.contains { $0.id == selectedID }, symbol: "chevron.right") {
                        show(group.name, ids: group.options.map(\.id))
                    }
                }
            }
            .padding(.bottom, NLSpacing.space6)
        }
    }

    private func cityList(_ name: String, _ cities: [RegionPickerOption]) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.space2) {
            Button { show(nil, ids: []) } label: {
                HStack(spacing: NLSpacing.space2) {
                    Image(systemName: "chevron.left")
                    Text(verbatim: name).font(NLTypography.bodyEmphasis)
                }
                .foregroundStyle(NLColor.textSecondary)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("region-back")
            ScrollView {
                VStack(spacing: NLSpacing.space2) {
                    ForEach(cities) { city in
                        row(city.label, identifier: "region-choice-\(city.id)", highlighted: false,
                            selected: city.id == (chosenID ?? selectedID), symbol: nil) { choose(city.id) }
                    }
                }
                .padding(.bottom, NLSpacing.space6)
            }
        }
    }

    private func row(
        _ label: String, identifier: String, highlighted: Bool, selected: Bool, symbol: String?,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack {
                Text(verbatim: label)
                    .font(NLTypography.bodyEmphasis)
                    .foregroundStyle(selected || highlighted ? NLColor.gamerPurpleLight : NLColor.textPrimary)
                Spacer()
                if selected {
                    Image(systemName: "checkmark").foregroundStyle(NLColor.gamerPurpleLight)
                }
                if let symbol {
                    Image(systemName: symbol).foregroundStyle(NLColor.textSecondary)
                }
            }
            .padding(.horizontal, NLSpacing.space4)
            .frame(minHeight: 56)
            .background(
                highlighted ? NLColor.gamerPurple.opacity(0.18) : NLColor.panel,
                in: RoundedRectangle(cornerRadius: NLRadius.md)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func show(_ group: String?, ids: [String]) {
        guard chosenID == nil else { return }
        map.clearSelection()
        map.focus(ids)
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.25)) { openGroup = group }
    }

    private func choose(_ id: String) {
        guard chosenID == nil else { return }
        chosenID = id
        map.selectRegion(id)
        Task { @MainActor in
            try? await Task.sleep(for: Self.confirmDelay)
            select(id)
        }
    }
}
