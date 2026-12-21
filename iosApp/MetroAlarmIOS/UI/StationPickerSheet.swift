import MetroShared
import SwiftUI

struct StationPickerSheet: View {
    let title: String
    let pack: MetroCityPack
    let closedStationIds: Set<String>
    let selectedStationId: String?
    let onSelect: (Station) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var query: String = ""
    @State private var selectedLineId: String?

    private var linesById: [String: MetroLine] {
        Dictionary(uniqueKeysWithValues: pack.lines.map { ($0.id, $0) })
    }

    private var filteredStations: [Station] {
        let normalizedQuery = query
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "ё", with: "е")

        return pack.stations.filter { station in
            if let lineFilter = selectedLineId, station.lineId != lineFilter {
                return false
            }
            if normalizedQuery.isEmpty { return true }
            let normalizedName = station.name.lowercased().replacingOccurrences(of: "ё", with: "е")
            return normalizedName.contains(normalizedQuery)
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        FilterChipButton(
                            label: "Все линии",
                            color: .accentColor,
                            isSelected: selectedLineId == nil
                        ) {
                            selectedLineId = nil
                        }
                        ForEach(pack.lines, id: \.id) { line in
                            FilterChipButton(
                                label: "\(line.number) • \(line.name)",
                                color: Color(metroHex: line.colorHex),
                                isSelected: selectedLineId == line.id
                            ) {
                                selectedLineId = (selectedLineId == line.id) ? nil : line.id
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                }

                if filteredStations.isEmpty {
                    ContentUnavailableView {
                        Label("Станции не найдены", systemImage: "magnifyingglass")
                    } actions: {
                        Button("Сбросить фильтр") {
                            query = ""
                            selectedLineId = nil
                        }
                    }
                } else {
                    List(filteredStations, id: \.id) { station in
                        let line = linesById[station.lineId]
                        let isClosed = station.isClosedForRepair || closedStationIds.contains(station.id)
                        Button {
                            guard !isClosed else { return }
                            onSelect(station)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                Text(line?.number ?? "?")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(contrastContentColor(forHex: line?.colorHex ?? "#4DA3FF"))
                                    .frame(width: 26, height: 26)
                                    .background(Color(metroHex: line?.colorHex ?? "#4DA3FF"), in: Circle())

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(station.name)
                                        .font(.body.weight(station.id == selectedStationId ? .bold : .regular))
                                        .foregroundStyle(isClosed ? .secondary : .primary)
                                    if isClosed {
                                        Text("Закрыта на ремонт — выбор недоступен")
                                            .font(.caption)
                                            .foregroundStyle(.red)
                                    } else if let line {
                                        Text(line.name)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                }

                                Spacer()

                                if station.id == selectedStationId {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(.blue)
                                }
                            }
                        }
                        .disabled(isClosed)
                    }
                    .listStyle(.plain)
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, prompt: "Поиск станции")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
            }
        }
    }
}

private struct FilterChipButton: View {
    let label: String
    let color: Color
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(isSelected ? color : Color.secondary.opacity(0.14), in: Capsule())
                .foregroundStyle(isSelected ? .white : .primary)
        }
    }
}
