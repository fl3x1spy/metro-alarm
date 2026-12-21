import MetroShared
import SwiftUI

struct InteractiveMetroMapScreen: View {
    @ObservedObject var viewModel: MetroViewModel
    @Environment(\.colorScheme) private var colorScheme

    @State private var scale: CGFloat = 1.0
    @State private var lastScale: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero
    @State private var pickerTarget: PickerTarget?

    private enum PickerTarget: Identifiable {
        case origin, destination
        var id: Int { self == .origin ? 0 : 1 }
    }

    private var palette: MetroPalette { MetroPalette.forScheme(colorScheme) }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                if let pack = viewModel.selectedPack {
                    GeometryReader { geo in
                        let canvasSize = geo.size
                        metroCanvas(pack: pack, size: canvasSize)
                            .scaleEffect(scale)
                            .offset(offset)
                            .gesture(dragGesture)
                            .simultaneousGesture(magnifyGesture)
                            .simultaneousGesture(
                                SpatialTapGesture().onEnded { value in
                                    let mapped = unprojectPoint(value.location, size: canvasSize)
                                    if let hit = nearestStation(in: pack, at: mapped, size: canvasSize) {
                                        viewModel.handleMapStationTap(hit)
                                    }
                                }
                            )
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(palette.mapBackground)
                            .clipped()
                    }

                    mapBottomCard(pack: pack)
                } else {
                    ProgressView("Загрузка схемы метро…")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .navigationTitle(viewModel.selectedPack?.name ?? "Схема метро")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        withAnimation(.spring(duration: 0.25)) {
                            scale = 1.0
                            lastScale = 1.0
                            offset = .zero
                            lastOffset = .zero
                        }
                    } label: {
                        Image(systemName: "arrow.counterclockwise")
                    }
                }
            }
            .sheet(item: $pickerTarget) { target in
                if let pack = viewModel.selectedPack {
                    StationPickerSheet(
                        title: target == .origin ? "Откуда (посадка)" : "Куда (выход)",
                        pack: pack,
                        closedStationIds: viewModel.closedStationIds,
                        selectedStationId: target == .origin ? viewModel.originStation?.id : viewModel.destinationStation?.id
                    ) { station in
                        if target == .origin {
                            viewModel.setOrigin(station)
                        } else {
                            viewModel.setDestination(station)
                        }
                    }
                }
            }
        }
    }

    private func metroCanvas(pack: MetroCityPack, size: CGSize) -> some View {
        let stationMap = Dictionary(uniqueKeysWithValues: pack.stations.map { ($0.id, $0) })
        let lineMap = Dictionary(uniqueKeysWithValues: pack.lines.map { ($0.id, $0) })
        let activeStationIds = Set(viewModel.computedPlan?.legs.flatMap { $0.stations.map(\.id) } ?? [])
        let hasActiveRoute = !activeStationIds.isEmpty

        return Canvas { context, drawSize in
            // 1. Водоёмы
            for poly in pack.waterPolygons {
                guard poly.points.count >= 2 else { continue }
                var path = Path()
                let pts = poly.points.map { CGPoint(x: CGFloat($0.x) * drawSize.width, y: CGFloat($0.y) * drawSize.height) }
                path.move(to: pts[0])
                for pt in pts.dropFirst() { path.addLine(to: pt) }
                if poly.closed {
                    path.closeSubpath()
                    context.fill(path, with: .color(palette.mapWater))
                } else {
                    context.stroke(
                        path,
                        with: .color(palette.mapWater),
                        style: StrokeStyle(lineWidth: CGFloat(poly.strokeWidthDp), lineCap: .round, lineJoin: .round)
                    )
                }
            }

            // 2. Перегоны
            for edge in pack.edges {
                guard let from = stationMap[edge.fromStationId],
                      let to = stationMap[edge.toStationId],
                      let fx = from.mapX?.floatValue, let fy = from.mapY?.floatValue,
                      let tx = to.mapX?.floatValue, let ty = to.mapY?.floatValue else { continue }

                let p1 = CGPoint(x: CGFloat(fx) * drawSize.width, y: CGFloat(fy) * drawSize.height)
                let p2 = CGPoint(x: CGFloat(tx) * drawSize.width, y: CGFloat(ty) * drawSize.height)
                var path = Path()
                path.move(to: p1)
                if let bx = edge.bendX?.floatValue, let by = edge.bendY?.floatValue {
                    path.addQuadCurve(
                        to: p2,
                        control: CGPoint(x: CGFloat(bx) * drawSize.width, y: CGFloat(by) * drawSize.height)
                    )
                } else {
                    path.addLine(to: p2)
                }

                let inRoute = activeStationIds.contains(from.id) && activeStationIds.contains(to.id)
                let lineColor = Color(metroHex: lineMap[from.lineId]?.colorHex ?? "#4DA3FF")
                let color = hasActiveRoute && !inRoute ? lineColor.opacity(0.24) : lineColor
                let width: CGFloat = inRoute ? 5.5 : 3.6
                context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round))
            }

            // 3. Пересадочные мостики
            for tr in pack.transfers {
                guard let a = stationMap[tr.stationAId],
                      let b = stationMap[tr.stationBId],
                      let ax = a.mapX?.floatValue, let ay = a.mapY?.floatValue,
                      let bx = b.mapX?.floatValue, let by = b.mapY?.floatValue else { continue }
                var path = Path()
                path.move(to: CGPoint(x: CGFloat(ax) * drawSize.width, y: CGFloat(ay) * drawSize.height))
                path.addLine(to: CGPoint(x: CGFloat(bx) * drawSize.width, y: CGFloat(by) * drawSize.height))
                context.stroke(path, with: .color(palette.mapTransferBridge), style: StrokeStyle(lineWidth: 5, lineCap: .round))
            }

            // 4. Станции и подписи
            for station in pack.stations {
                guard let mx = station.mapX?.floatValue, let my = station.mapY?.floatValue else { continue }
                let center = CGPoint(x: CGFloat(mx) * drawSize.width, y: CGFloat(my) * drawSize.height)
                let isOrigin = station.id == viewModel.originStation?.id
                let isDest = station.id == viewModel.destinationStation?.id
                let isClosed = viewModel.isStationEffectivelyClosed(station)
                let inRoute = activeStationIds.contains(station.id)
                let lineColor = Color(metroHex: lineMap[station.lineId]?.colorHex ?? "#4DA3FF")

                let radius: CGFloat = (isOrigin || isDest) ? 7.5 : (inRoute ? 5.5 : 4.2)
                let rect = CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
                let fillColor: Color
                if isOrigin {
                    fillColor = palette.mapOriginPin
                } else if isDest {
                    fillColor = palette.mapDestinationPin
                } else if isClosed {
                    fillColor = palette.mapClosedStation
                } else if hasActiveRoute && !inRoute {
                    fillColor = lineColor.opacity(0.32)
                } else {
                    fillColor = lineColor
                }

                context.fill(Path(ellipseIn: rect), with: .color(fillColor))
                context.stroke(Path(ellipseIn: rect), with: .color(palette.mapStationStroke), lineWidth: 1.5)

                let textColor = (hasActiveRoute && !inRoute && !isOrigin && !isDest)
                    ? palette.mapLabelDimmed
                    : palette.mapLabelText
                let font = Font.system(size: (isOrigin || isDest) ? 9.5 : 8.0, weight: (isOrigin || isDest || inRoute) ? .bold : .medium)
                let resolved = context.resolve(Text(station.name).font(font).foregroundColor(textColor))
                let textSize = resolved.measure(in: CGSize(width: 90, height: 32))
                let anchor = labelOrigin(for: station.labelPos, center: center, textSize: textSize, radius: radius)
                context.draw(resolved, in: CGRect(origin: anchor, size: textSize))
            }
        }
        .frame(width: size.width, height: size.height)
    }

    private func mapBottomCard(pack: MetroCityPack) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                Button {
                    pickerTarget = .origin
                } label: {
                    StationPill(
                        label: "Откуда",
                        station: viewModel.originStation?.name ?? "Выбрать",
                        dotColor: palette.mapOriginPin,
                        palette: palette
                    )
                }

                Button {
                    viewModel.swapStations()
                } label: {
                    Image(systemName: "arrow.left.arrow.right")
                        .font(.subheadline.weight(.bold))
                        .frame(width: 34, height: 34)
                        .background(palette.mapPillSurface, in: Circle())
                        .foregroundStyle(palette.onBackground)
                }

                Button {
                    pickerTarget = .destination
                } label: {
                    StationPill(
                        label: "Куда",
                        station: viewModel.destinationStation?.name ?? "Выбрать",
                        dotColor: palette.mapDestinationPin,
                        palette: palette
                    )
                }
            }

            if let plan = viewModel.computedPlan {
                HStack {
                    Text("\(Int(plan.totalStops)) ост. • ~\(Int(plan.totalEstimatedSec) / 60) мин • \(Int(plan.transfersCount)) перес.")
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .foregroundStyle(palette.onSurfaceVariant)
                    Spacer()
                    Button("Поехали") {
                        viewModel.selectedTab = 1
                    }
                    .font(.caption.weight(.bold))
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
                }
            }
        }
        .padding(12)
        .background(palette.mapPanelSurface.opacity(0.95), in: RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
        .padding(.horizontal, 12)
        .padding(.bottom, 10)
    }

    private var dragGesture: some Gesture {
        DragGesture()
            .onChanged { value in
                offset = CGSize(
                    width: lastOffset.width + value.translation.width,
                    height: lastOffset.height + value.translation.height
                )
            }
            .onEnded { _ in
                lastOffset = offset
            }
    }

    private var magnifyGesture: some Gesture {
        MagnifyGesture()
            .onChanged { value in
                let next = min(max(lastScale * value.magnification, 0.85), 3.6)
                scale = next
            }
            .onEnded { _ in
                lastScale = scale
            }
    }

    private func unprojectPoint(_ point: CGPoint, size: CGSize) -> CGPoint {
        let center = CGPoint(x: size.width / 2, y: size.height / 2)
        return CGPoint(
            x: ((point.x - center.x - offset.width) / scale) + center.x,
            y: ((point.y - center.y - offset.height) / scale) + center.y
        )
    }

    private func nearestStation(in pack: MetroCityPack, at point: CGPoint, size: CGSize) -> Station? {
        var best: Station?
        var bestDist: CGFloat = 24
        for station in pack.stations {
            guard let mx = station.mapX?.floatValue, let my = station.mapY?.floatValue else { continue }
            let sx = CGFloat(mx) * size.width
            let sy = CGFloat(my) * size.height
            let dist = hypot(point.x - sx, point.y - sy)
            if dist < bestDist {
                bestDist = dist
                best = station
            }
        }
        return best
    }

    private func labelOrigin(for pos: String, center: CGPoint, textSize: CGSize, radius: CGFloat) -> CGPoint {
        let pad = radius + 3
        switch pos {
        case "LEFT":
            return CGPoint(x: center.x - pad - textSize.width, y: center.y - textSize.height / 2)
        case "TOP":
            return CGPoint(x: center.x - textSize.width / 2, y: center.y - pad - textSize.height)
        case "BOTTOM":
            return CGPoint(x: center.x - textSize.width / 2, y: center.y + pad)
        case "TOP_LEFT":
            return CGPoint(x: center.x - pad - textSize.width, y: center.y - pad - textSize.height)
        case "TOP_RIGHT":
            return CGPoint(x: center.x + pad, y: center.y - pad - textSize.height)
        case "BOTTOM_LEFT":
            return CGPoint(x: center.x - pad - textSize.width, y: center.y + pad)
        case "BOTTOM_RIGHT":
            return CGPoint(x: center.x + pad, y: center.y + pad)
        default:
            return CGPoint(x: center.x + pad, y: center.y - textSize.height / 2)
        }
    }
}

private struct StationPill: View {
    let label: String
    let station: String
    let dotColor: Color
    let palette: MetroPalette

    var body: some View {
        HStack(spacing: 6) {
            Circle().fill(dotColor).frame(width: 8, height: 8)
            VStack(alignment: .leading, spacing: 1) {
                Text(label)
                    .font(.caption2)
                    .foregroundStyle(palette.onSurfaceVariant)
                Text(station)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.onBackground)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity)
        .background(palette.mapCardSurface, in: RoundedRectangle(cornerRadius: 12))
    }
}
