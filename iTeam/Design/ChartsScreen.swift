import Charts
import SwiftUI

/// Shows the same charts a module puts in its PDF, live in the app (pie, bar, line).
struct ChartsScreen: View {
    let title: String
    let charts: [PDFChart]

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                ForEach(Array(charts.enumerated()), id: \.offset) { _, c in
                    ChartCard(chart: c)
                }
                if charts.isEmpty { Text("Add a few records to see graphs.").foregroundStyle(.secondary).padding(.top, 40) }
            }
            .padding()
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .lookScreen()
    }
}

struct ChartCard: View {
    let chart: PDFChart
    private static let palette: [UInt32] = [0x5B8DEF, 0x34C759, 0xFF9500, 0xAF52DE, 0xFF3B30, 0x5AC8FA, 0xFFCC00, 0x8E8E93, 0x30B0C7, 0xFF2D55]

    private func color(_ i: Int) -> Color { Color(hex: chart.colors.flatMap { i < $0.count ? $0[i] : nil } ?? Self.palette[i % Self.palette.count]) }
    private var points: [(i: Int, label: String, value: Double)] { chart.labels.indices.map { ($0, chart.labels[$0], $0 < chart.values.count ? chart.values[$0] : 0) } }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(chart.title).font(.headline)
            if points.allSatisfy({ $0.value == 0 }) {
                Text("Nothing to show yet").font(.subheadline).foregroundStyle(.secondary).frame(maxWidth: .infinity, minHeight: 80)
            } else {
                switch chart.kind {
                case .pie: pie
                case .bar: bar
                case .line: line
                }
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .lookCard()
    }

    private var pie: some View {
        HStack(alignment: .center, spacing: 14) {
            Chart(points, id: \.i) { p in
                SectorMark(angle: .value("Value", p.value), innerRadius: .ratio(0.55), angularInset: 1.5)
                    .foregroundStyle(color(p.i))
            }
            .frame(width: 140, height: 140)
            VStack(alignment: .leading, spacing: 5) {
                let total = max(points.reduce(0) { $0 + $1.value }, 1)
                ForEach(points.filter { $0.value > 0 }, id: \.i) { p in
                    HStack(spacing: 6) {
                        Circle().fill(color(p.i)).frame(width: 9, height: 9)
                        Text(p.label).font(.caption).lineLimit(1)
                        Spacer(minLength: 4)
                        Text("\(fmt(p.value)) · \(Int((p.value / total * 100).rounded()))%").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private var bar: some View {
        Chart(points, id: \.i) { p in
            BarMark(x: .value("Item", p.label), y: .value("Value", p.value))
                .foregroundStyle(color(chart.colors != nil ? p.i : 0).gradient)
                .cornerRadius(5)
                .annotation(position: .top) { if p.value > 0 { Text(fmt(p.value)).font(.caption2).foregroundStyle(.secondary) } }
        }
        .chartXAxis { AxisMarks { _ in AxisValueLabel().font(.caption2) } }
        .frame(height: 210)
    }

    private var line: some View {
        Chart(points, id: \.i) { p in
            LineMark(x: .value("When", p.label), y: .value("Value", p.value)).interpolationMethod(.catmullRom)
            AreaMark(x: .value("When", p.label), y: .value("Value", p.value)).foregroundStyle(color(0).opacity(0.15).gradient)
            PointMark(x: .value("When", p.label), y: .value("Value", p.value))
        }
        .foregroundStyle(color(0))
        .frame(height: 190)
    }

    private func fmt(_ v: Double) -> String {
        if v >= 100_000 { return String(format: "%.1fL", v / 100_000) }
        if v >= 1000 { return String(format: "%.1fk", v / 1000) }
        return v == v.rounded() ? String(Int(v)) : String(format: "%.1f", v)
    }
}
