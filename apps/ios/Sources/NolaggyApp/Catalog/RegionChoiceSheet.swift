import SwiftUI
import NolaggyDesign

/// Escolha de servidor, antes e durante o teste.
struct RegionChoiceSheet: View {
    let choices: [RegionChoice]
    let selectedID: String?
    let select: (String) -> Void
    @State private var map = RouteMapController()

    var body: some View {
        RegionPicker(
            title: AppLocalization.string("region.choose.title", comment: ""),
            options: choices.map { RegionPickerOption(id: $0.id, label: $0.label, group: $0.group) },
            selectedID: selectedID,
            map: map,
            mapView: RouteMapPresentation.mapView(map),
            select: select
        )
        .presentationBackground(NLColor.surface)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .preferredColorScheme(.dark)
        .onAppear { RouteMapPresentation.ensureUser(map) }
    }
}
