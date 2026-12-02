// Composes the Google Play phone screenshots from Debug store-tour captures.
//
//   swift tools/play-gallery.swift <captures-dir> <output-dir>
//
// <captures-dir> holds 1080 × 2400 emulator captures of the LayoutTourActivity store scenes (store-map,
// store-folder, store-friend, store-requests, store-timed; see StoreTour.java). The output is four opaque
// 1080 × 1920 (9:16) PNGs, the size Play asks for to feature an app. The park scenery, colours and headers
// follow the iPhone App Store gallery (StoreGallery.swift in the iOS repository) so both stores look alike.
//
// Each panel is laid out in a 440 × 782-point canvas (the iPhone gallery's panel width) and rendered at
// 1080 / 440 scale. Android surfaces are opaque Material cards, so cropping real captures shows them faithfully.

import AppKit
import SwiftUI

let arguments = CommandLine.arguments
guard arguments.count == 3 else {
    FileHandle.standardError.write("usage: swift tools/play-gallery.swift <captures-dir> <output-dir>\n".data(using: .utf8)!)
    exit(64)
}
let capturesDir = URL(fileURLWithPath: arguments[1])
let outputDir = URL(fileURLWithPath: arguments[2])

let panelSize = CGSize(width: 440, height: 440.0 * 16 / 9)   // 9:16
let outputWidth: CGFloat = 1080
/// The iPhone gallery's panel is 956 points tall; Play's 9:16 panel keeps its bottom (path, fences and hills).
let sceneryLift: CGFloat = 956 - panelSize.height

// MARK: - Captures

func capture(_ name: String) -> NSImage {
    let url = capturesDir.appendingPathComponent(name + ".png")
    guard let image = NSImage(contentsOf: url) else { fatalError("missing capture \(url.path)") }
    return image
}

/// A pixel rectangle of a capture as its own image.
func crop(_ name: String, x0: Int, y0: Int, x1: Int, y1: Int) -> NSImage {
    let source = capture(name)
    guard let cg = source.cgImage(forProposedRect: nil, context: nil, hints: nil),
          let cropped = cg.cropping(to: CGRect(x: x0, y: y0, width: x1 - x0, height: y1 - y0)) else {
        fatalError("cannot crop \(name)")
    }
    return NSImage(cgImage: cropped, size: NSSize(width: cropped.width, height: cropped.height))
}

// MARK: - Colours and type (as in the iPhone gallery)

enum GalleryColors {
    static let navy = Color(red: 0x12 / 255, green: 0x32 / 255, blue: 0x4F / 255)
    static let blue = Color(red: 0x2C / 255, green: 0x6C / 255, blue: 0x9C / 255)
    static let accent = Color(red: 0x5C / 255, green: 0xAE / 255, blue: 0xF1 / 255)
    static let shadow = navy.opacity(0.16)
}

struct GalleryHeader: View {
    let title: String
    let subtitle: String
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.system(size: 41, weight: .heavy, design: .rounded))
                .lineSpacing(-6)
                .foregroundStyle(GalleryColors.navy)
            Capsule().fill(GalleryColors.accent).frame(width: 43, height: 4.7).padding(.top, 8)
            Text(subtitle)
                .font(.system(size: 22, weight: .semibold, design: .rounded))
                .foregroundStyle(GalleryColors.blue)
                .lineSpacing(-1)
                .frame(maxWidth: 367, alignment: .leading)
                .padding(.top, 11)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.leading, 36.7)
        .padding(.top, 46)
    }
}

struct GalleryCaption: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text)
            .font(.system(size: 22, weight: .bold, design: .rounded))
            .foregroundStyle(GalleryColors.navy)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// A captured Android surface, clipped to its own rounded corners and floated with the gallery's shadow.
struct Card: View {
    let image: NSImage
    let width: CGFloat
    /// Corner radius in capture pixels.
    let radius: CGFloat
    var body: some View {
        let scale = width / image.size.width
        Image(nsImage: image).resizable().interpolation(.high)
            .frame(width: width, height: image.size.height * scale)
            .clipShape(RoundedRectangle(cornerRadius: radius * scale, style: .continuous))
            .shadow(color: GalleryColors.shadow, radius: 14, y: 6)
    }
}

/// A plain modern Android phone: the full capture in a thin dark bezel with a centred punch-hole camera.
struct GalleryPhone: View {
    let screen: NSImage
    let width: CGFloat
    var body: some View {
        let bezel: CGFloat = 6.5
        let inner = width - 2 * bezel
        let innerHeight = inner * screen.size.height / screen.size.width
        ZStack(alignment: .top) {
            RoundedRectangle(cornerRadius: 30, style: .continuous).fill(Color(white: 0.09))
            Image(nsImage: screen).resizable().interpolation(.high)
                .frame(width: inner, height: innerHeight)
                .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                .padding(.top, bezel)
            Circle().fill(Color(white: 0.06)).frame(width: 9, height: 9).padding(.top, bezel + 8)
        }
        .frame(width: width, height: innerHeight + 2 * bezel)
        .shadow(color: GalleryColors.navy.opacity(0.25), radius: 18, y: 10)
    }
}

// MARK: - Scenery (ported from the iPhone gallery's GalleryBackground)

/// One landscape across the gallery: sky to mint, rolling hills, cute trees, fences, benches and a winding path.
/// Drawn in the iPhone gallery's 440 × 956 frame; panel 4 reuses panel 1's trees and fittings one stretch along.
struct GalleryBackground: View {
    let panel: Int
    private static let panelWidth: CGFloat = 440
    static let gap: CGFloat = 24
    private static let stretch: CGFloat = 3 * (panelWidth + gap)
    private var originX: CGFloat { CGFloat(max(panel, 1) - 1) * (Self.panelWidth + Self.gap) }

    private let backHill = Hill(base: 772, amplitude: 26, wavelength: 520, phase: 0.4)
    private let frontHill = Hill(base: 832, amplitude: 17, wavelength: 410, phase: 1.9)

    var body: some View {
        let h: CGFloat = 956
        ZStack(alignment: .topLeading) {
            LinearGradient(colors: [Color(red: 0.90, green: 0.95, blue: 0.99), Color(red: 0.94, green: 0.97, blue: 0.95),
                                    Color(red: 0.87, green: 0.94, blue: 0.89)], startPoint: .top, endPoint: .bottom)
            hill(backHill, height: h).fill(Color(red: 0.81, green: 0.92, blue: 0.79).opacity(0.8))
            ForEach(Array(Self.repeated(Self.farTrees).enumerated()), id: \.offset) { _, t in tree(t, far: true) }
            hill(frontHill, height: h).fill(Color(red: 0.73, green: 0.88, blue: 0.67))
            meadow
            ForEach(Array(Self.repeated(Self.nearTrees).enumerated()), id: \.offset) { _, t in tree(t, far: false) }
            ForEach(Array(Self.fences.enumerated()), id: \.offset) { _, f in fence(from: f.0, to: f.1) }
            ForEach(Array(Self.benches.enumerated()), id: \.offset) { _, x in bench(at: x) }
            path().stroke(Color(red: 0.86, green: 0.80, blue: 0.62).opacity(0.7), style: StrokeStyle(lineWidth: 17, lineCap: .round, lineJoin: .round))
            path().stroke(Color(red: 0.98, green: 0.93, blue: 0.79), style: StrokeStyle(lineWidth: 13, lineCap: .round, lineJoin: .round))
            ForEach(Array(stride(from: originX + 8, to: originX + Self.panelWidth, by: 37).enumerated()), id: \.offset) { _, x in
                let i = Int((x - 8) / 37)
                Circle().fill(Self.flowerColors[i % Self.flowerColors.count]).frame(width: 5, height: 5)
                    .position(x: x - originX, y: Self.pathY(x) + (i % 2 == 0 ? 16 : -16) + CGFloat(i % 3) * 2)
            }
        }
        .frame(width: Self.panelWidth, height: h)
        .clipped()
    }

    static func pathY(_ gx: CGFloat) -> CGFloat {
        928 + 5 * sin(2 * .pi * gx / 360 + 0.6) + 2 * sin(2 * .pi * gx / 170)
    }

    private func path() -> Path {
        Path { p in
            var x: CGFloat = -10
            p.move(to: CGPoint(x: x, y: Self.pathY(originX + x)))
            while x <= Self.panelWidth + 10 { x += 4; p.addLine(to: CGPoint(x: x, y: Self.pathY(originX + x))) }
        }
    }

    private struct Hill {
        let base: CGFloat, amplitude: CGFloat, wavelength: CGFloat, phase: CGFloat
        func y(at x: CGFloat) -> CGFloat { base + amplitude * sin(2 * .pi * x / wavelength + phase) }
    }

    private func hill(_ hill: Hill, height: CGFloat) -> Path {
        Path { p in
            var x: CGFloat = -10
            p.move(to: CGPoint(x: x, y: hill.y(at: originX + x)))
            while x <= Self.panelWidth + 10 { x += 6; p.addLine(to: CGPoint(x: x, y: hill.y(at: originX + x))) }
            p.addLine(to: CGPoint(x: x, y: height))
            p.addLine(to: CGPoint(x: -10, y: height))
            p.closeSubpath()
        }
    }

    private var meadow: some View {
        Canvas { context, size in
            let start = Int((originX / 33).rounded(.down))
            let end = Int(((originX + size.width) / 33).rounded(.up))
            for i in start...end {
                let x = CGFloat(i) * 33 + CGFloat((i * 7) % 13)
                let y = min(frontHill.y(at: x) + CGFloat(12 + (i * 11) % 54), Self.pathY(x) - 29)
                let localX = x - originX
                let blades = Path { path in
                    path.move(to: CGPoint(x: localX - 4, y: y - 4))
                    path.addQuadCurve(to: CGPoint(x: localX, y: y), control: CGPoint(x: localX - 1, y: y - 3))
                    path.addQuadCurve(to: CGPoint(x: localX + 5, y: y - 5), control: CGPoint(x: localX + 2, y: y - 4))
                    path.move(to: CGPoint(x: localX, y: y))
                    path.addLine(to: CGPoint(x: localX + 1, y: y - 7))
                }
                context.stroke(blades, with: .color(Color(red: 0.38, green: 0.62, blue: 0.33).opacity(0.45)),
                               style: StrokeStyle(lineWidth: 1.4, lineCap: .round))
            }
        }
    }

    private enum Kind { case round, pine, bush }

    private struct Tree {
        let x: CGFloat, depth: CGFloat, size: CGFloat, kind: Kind
        init(_ x: CGFloat, _ depth: CGFloat, _ size: CGFloat, _ kind: Kind) {
            self.x = x; self.depth = depth; self.size = size; self.kind = kind
        }
    }

    /// The iPhone gallery's three panels of trees, then panel 1's again for Play's fourth panel.
    private static func repeated(_ trees: [Tree]) -> [Tree] {
        trees + trees.filter { $0.x < panelWidth + gap }.map { Tree($0.x + stretch, $0.depth, $0.size, $0.kind) }
    }

    private static let farTrees: [Tree] = [
        .init(18, 17, 35, .pine), .init(53, 24, 25, .round), .init(105, 16, 30, .round),
        .init(149, 31, 22, .bush), .init(229, 21, 28, .pine), .init(304, 15, 33, .round),
        .init(346, 26, 24, .bush), .init(391, 18, 35, .pine), .init(427, 16, 30, .round),
        .init(487, 22, 35, .round), .init(533, 28, 26, .bush), .init(599, 15, 32, .pine),
        .init(650, 30, 25, .round), .init(698, 18, 34, .pine), .init(756, 27, 28, .round),
        .init(799, 36, 21, .bush), .init(855, 20, 37, .round), .init(903, 15, 34, .pine),
        .init(964, 22, 31, .pine), .init(1007, 28, 29, .round), .init(1057, 35, 26, .bush),
        .init(1118, 22, 34, .round), .init(1181, 17, 33, .pine), .init(1219, 27, 26, .round),
        .init(1270, 34, 27, .bush), .init(1321, 19, 35, .round), .init(1360, 18, 31, .pine),
    ]
    private static let nearTrees: [Tree] = [
        .init(14, 48, 54, .round), .init(77, 41, 30, .bush), .init(168, 28, 42, .pine),
        .init(259, 56, 26, .bush), .init(349, 36, 44, .round), .init(418, 32, 55, .pine),
        .init(452, 63, 30, .bush), .init(487, 36, 48, .round), .init(575, 47, 34, .bush),
        .init(677, 31, 51, .pine), .init(742, 42, 28, .bush), .init(863, 43, 54, .round),
        .init(916, 36, 57, .pine), .init(954, 54, 28, .bush), .init(1031, 31, 44, .round),
        .init(1132, 60, 29, .bush), .init(1200, 32, 51, .pine), .init(1265, 49, 32, .bush),
        .init(1341, 35, 53, .round),
    ]
    /// Panel 1: fence left, bench right. Panel 2: bench left, fence right. Panel 3: fence, bench, fence.
    /// Panel 4: bench left, fence right, so neighbouring panels never repeat a layout.
    private static let fences: [(CGFloat, CGFloat)] = [(34, 124), (712, 840), (980, 1060), (1250, 1346), (1716, 1820)]
    private static let benches: [CGFloat] = [300, 552, 1160, 1490]
    private static let flowerColors: [Color] = [
        Color(red: 1, green: 0.78, blue: 0.35), Color(red: 1, green: 0.62, blue: 0.62), .white,
    ]
    private static let wood = Color(red: 0.60, green: 0.42, blue: 0.27)
    private static let woodLight = Color(red: 0.74, green: 0.55, blue: 0.36)

    /// A rail fence following the path: even posts, two rails, "/" and "\" braces at the ends.
    @ViewBuilder private func fence(from start: CGFloat, to end: CGFloat) -> some View {
        let lift: CGFloat = 12
        let count = max(1, Int(((end - start) / 16).rounded()))
        let spacing = (end - start) / CGFloat(count)
        let posts = (0...count).map { start + CGFloat($0) * spacing }
        let ground: (CGFloat) -> CGFloat = { Self.pathY($0) - lift + 1 }
        let rail: (CGFloat, Int) -> CGFloat = { Self.pathY($0) - lift - 6 - CGFloat($1) * 7 }
        ZStack(alignment: .topLeading) {
            ForEach(0..<2) { r in
                Path { p in
                    var x = start
                    p.move(to: CGPoint(x: x - originX, y: rail(x, r)))
                    while x < end { x = min(end, x + 4); p.addLine(to: CGPoint(x: x - originX, y: rail(x, r))) }
                }
                .stroke(Self.woodLight, style: StrokeStyle(lineWidth: 2.6, lineCap: .butt))
            }
            Path { p in
                p.move(to: CGPoint(x: start - 9 - originX, y: ground(start - 9)))
                p.addLine(to: CGPoint(x: start - originX, y: rail(start, 1)))
                p.move(to: CGPoint(x: end + 9 - originX, y: ground(end + 9)))
                p.addLine(to: CGPoint(x: end - originX, y: rail(end, 1)))
            }
            .stroke(Self.wood, style: StrokeStyle(lineWidth: 3, lineCap: .round))
            ForEach(Array(posts.enumerated()), id: \.offset) { _, x in
                RoundedRectangle(cornerRadius: 1.2).fill(Self.wood)
                    .frame(width: 3.4, height: 18)
                    .position(x: x - originX, y: Self.pathY(x) - lift - 8)
            }
        }
    }

    @ViewBuilder private func bench(at x: CGFloat) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 1.5).fill(Self.woodLight).frame(width: 30, height: 4).offset(y: -9)
            RoundedRectangle(cornerRadius: 1.5).fill(Self.wood).frame(width: 34, height: 4).offset(y: -1)
            HStack(spacing: 22) {
                Rectangle().fill(Self.wood).frame(width: 3, height: 9)
                Rectangle().fill(Self.wood).frame(width: 3, height: 9)
            }
            .offset(y: 5)
            HStack(spacing: 24) {
                Rectangle().fill(Self.wood).frame(width: 2.4, height: 9)
                Rectangle().fill(Self.wood).frame(width: 2.4, height: 9)
            }
            .offset(y: -6)
        }
        .position(x: x - originX, y: Self.pathY(x) - 14)
    }

    @ViewBuilder private func tree(_ t: Tree, far: Bool) -> some View {
        let leaf = far ? Color(red: 0.62, green: 0.82, blue: 0.58) : Color(red: 0.42, green: 0.72, blue: 0.40)
        let light = far ? Color(red: 0.72, green: 0.88, blue: 0.66) : Color(red: 0.56, green: 0.82, blue: 0.48)
        let trunk = Color(red: 0.62, green: 0.46, blue: 0.32).opacity(far ? 0.6 : 1)
        let s = t.size
        let hillside = far ? backHill : frontHill
        let y = min(hillside.y(at: t.x) + t.depth, Self.pathY(t.x) - 28)
        ZStack(alignment: .bottom) {
            switch t.kind {
            case .round:
                RoundedRectangle(cornerRadius: s * 0.04).fill(trunk).frame(width: s * 0.14, height: s * 0.42)
                ZStack {
                    Circle().fill(leaf).frame(width: s * 0.62).offset(x: -s * 0.17, y: s * 0.06)
                    Circle().fill(leaf).frame(width: s * 0.62).offset(x: s * 0.17, y: s * 0.06)
                    Circle().fill(leaf).frame(width: s * 0.72).offset(y: -s * 0.12)
                    Circle().fill(light).frame(width: s * 0.26).offset(x: -s * 0.12, y: -s * 0.2)
                }
                .offset(y: -s * 0.42)
            case .pine:
                RoundedRectangle(cornerRadius: s * 0.04).fill(trunk).frame(width: s * 0.12, height: s * 0.22)
                ForEach(0..<3) { k in
                    Triangle().fill(k == 0 ? light : leaf)
                        .frame(width: s * (0.42 + 0.16 * CGFloat(2 - k)), height: s * 0.36)
                        .offset(y: -s * (0.16 + 0.22 * CGFloat(2 - k)))
                }
            case .bush:
                ZStack {
                    Circle().fill(leaf).frame(width: s * 0.7).offset(x: -s * 0.3)
                    Circle().fill(leaf).frame(width: s * 0.9)
                    Circle().fill(leaf).frame(width: s * 0.7).offset(x: s * 0.3)
                    Circle().fill(light).frame(width: s * 0.25).offset(x: -s * 0.12, y: -s * 0.18)
                }
            }
        }
        .frame(width: s * 1.6, height: s * 1.6, alignment: .bottom)
        .background(alignment: .bottom) {
            Ellipse()
                .fill(Color(red: 0.27, green: 0.47, blue: 0.22).opacity(far ? 0.12 : 0.19))
                .frame(width: s * 0.73, height: s * 0.17)
                .offset(x: s * 0.1, y: s * 0.065)
        }
        .position(x: t.x - originX, y: y - s * 0.8)
    }
}

struct Triangle: Shape {
    func path(in r: CGRect) -> Path {
        Path { p in p.move(to: CGPoint(x: r.midX, y: r.minY)); p.addLine(to: CGPoint(x: r.maxX, y: r.maxY)); p.addLine(to: CGPoint(x: r.minX, y: r.maxY)); p.closeSubpath() }
    }
}

// MARK: - Panels

/// A Play panel: scenery, header, and content centred in the open sky between the header and the fences.
struct Panel<Content: View>: View {
    let number: Int
    let title: String
    let subtitle: String
    @ViewBuilder let content: () -> Content
    var body: some View {
        ZStack(alignment: .topLeading) {
            GalleryBackground(panel: number).offset(y: -sceneryLift)
            GalleryHeader(title: title, subtitle: subtitle)
            content()
        }
        .frame(width: panelSize.width, height: panelSize.height, alignment: .topLeading)
        .clipped()
    }
}

/// The open band between the header's subtitle and the fences, where every panel's content sits.
let band = (top: CGFloat(230), bottom: CGFloat(708))

/// Cards laid out in one column, centred vertically in the band.
/// `centred` sizes the column to its widest item and centres that group, keeping its items left-aligned.
struct Column<Content: View>: View {
    var centred = false
    @ViewBuilder let content: () -> Content
    var body: some View {
        VStack(alignment: .leading, spacing: 8) { content() }
            .fixedSize(horizontal: centred, vertical: false)
            .frame(width: centred ? nil : 368, alignment: .leading)
            .frame(width: panelSize.width, height: band.bottom - band.top)
            .offset(y: band.top)
    }
}

let barWidth: CGFloat = 368
/// Points per capture pixel for the folder and its bar, a little larger than the friend card so the tiles read.
let folderScale: CGFloat = barWidth / 1080 * 1.5

// Capture rectangles (pixels in the 1080 × 2400 captures). Cards include their 1dp outline where they have one.
let mapScreen = capture("store-map-clear")                                    // no app bar: the enlarged one stands in for it
let enlargedBar = crop("store-map", x0: 0, y0: 2169, x1: 441, y1: 2337)                  // Sam, Amelia, Jonah
let folderCard = crop("store-folder", x0: 47, y0: 1762, x1: 479, y1: 2134)          // inside its 1dp outline
let folderBar = crop("store-folder", x0: 0, y0: 2169, x1: 304, y1: 2337)                 // Family and Jonah
let friendCard = crop("store-friend", x0: 21, y0: 1657, x1: 1059, y1: 2148)
let requestCard = crop("store-requests", x0: 42, y0: 387, x1: 1038, y1: 701)
let timedSheet = crop("store-timed", x0: 0, y0: 1337, x1: 1080, y1: 2169)

/// One feature per panel where it fits: Play's 9:16 panel is short, so each panel shows one idea at a size people
/// can read. The folders panel is last because it's the least distinctive feature; a groups panel may replace it.
let panels: [(String, AnyView)] = [
    ("01-map", AnyView(Panel(number: 1, title: "See where\neveryone is", subtitle: "Your map. Even our servers\ncan't see it.") {
        // The whole phone shows, as on iPhone: the enlarged bar floats over the lower map, above the phone's chin.
        ZStack {
            GalleryPhone(screen: mapScreen, width: 212).position(x: 220, y: band.top + 4 + 229)
            Card(image: enlargedBar, width: 262, radius: 40).position(x: 220, y: 596)
        }
        .frame(width: panelSize.width, height: panelSize.height)
    })),
    ("02-friend", AnyView(Panel(number: 2, title: "Your people,\nat a glance", subtitle: "Battery, place, and pace,\none tap away.") {
        Column {
            GalleryCaption("Share from any platform,\nnot just Android")
            Card(image: friendCard, width: barWidth, radius: 22)
        }
    })),
    ("03-requests", AnyView(Panel(number: 3, title: "Choose who\ncan see you", subtitle: "Nobody sees you until you say yes.") {
        Column {
            GalleryCaption("Approve, deny, or block requests")
            Card(image: requestCard, width: barWidth, radius: 32)
            GalleryCaption("Share for just this trip").padding(.top, 12)
            Card(image: timedSheet, width: barWidth, radius: 22)
        }
    })),
    ("04-folders", AnyView(Panel(number: 4, title: "Family here,\nfriends there", subtitle: "Sort everyone into folders.") {
        Column(centred: true) {
            Card(image: folderCard, width: folderCard.size.width * folderScale, radius: 36)
            Card(image: folderBar, width: folderBar.size.width * folderScale, radius: 40)
        }
    })),
]

// MARK: - Render

try FileManager.default.createDirectory(at: outputDir, withIntermediateDirectories: true)
MainActor.assumeIsolated {
    for (name, view) in panels {
        let renderer = ImageRenderer(content: view.environment(\.colorScheme, .light))
        renderer.scale = outputWidth / panelSize.width
        guard let cg = renderer.cgImage else { fatalError("render failed for \(name)") }
        // Flatten onto opaque RGB: Play rejects nothing for alpha, but opaque PNGs are smaller and safer.
        let width = Int(outputWidth), height = Int((panelSize.height * outputWidth / panelSize.width).rounded())
        let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                                space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        context.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        let rep = NSBitmapImageRep(cgImage: context.makeImage()!)
        let url = outputDir.appendingPathComponent(name + ".png")
        try! rep.representation(using: .png, properties: [:])!.write(to: url)
        print("\(url.lastPathComponent): \(width) × \(height)")
    }
}
