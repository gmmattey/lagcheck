import AppKit
import ImageIO
import UniformTypeIdentifiers
import Foundation

// Uso: swift compose-card.swift [raiz-do-repo | shared]
// Cartão oficial do App Clip (Decisão 162): 1800x1200, PNG RGB opaco (sem canal alpha), sem texto.
let arg = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : FileManager.default.currentDirectoryPath
let baseURL = URL(fileURLWithPath: arg).standardizedFileURL
let fm = FileManager.default

let sharedURL: URL
if fm.fileExists(atPath: baseURL.appendingPathComponent("shared/design-system/assets/brand/wordmark-primary.svg").path) {
    sharedURL = baseURL.appendingPathComponent("shared")
} else if fm.fileExists(atPath: baseURL.appendingPathComponent("design-system/assets/brand/wordmark-primary.svg").path) {
    sharedURL = baseURL
} else {
    fputs("Erro: informe a raiz do repositório ou a pasta shared/.\n", stderr)
    exit(1)
}

let brandURL = sharedURL.appendingPathComponent("design-system/assets/brand/wordmark-primary.svg")
guard let brand = NSImage(contentsOf: brandURL) else {
    fputs("Erro: não foi possível carregar \(brandURL.path)\n", stderr)
    exit(1)
}

let W = 1800
let H = 1200
let c = CGContext(
    data: nil,
    width: W,
    height: H,
    bitsPerComponent: 8,
    bytesPerRow: 0,
    space: CGColorSpace(name: CGColorSpace.sRGB)!,
    bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
)!
c.interpolationQuality = .high

func color(_ hex: Int, _ a: CGFloat = 1) -> CGColor {
    CGColor(
        srgbRed: CGFloat((hex >> 16) & 255) / 255,
        green: CGFloat((hex >> 8) & 255) / 255,
        blue: CGFloat(hex & 255) / 255,
        alpha: a
    )
}

// Fundo full bleed com o mesmo gradiente escuro dos Cabeçalhos 2.0
let bg = CGGradient(
    colorsSpace: nil,
    colors: [color(0x0B0D13), color(0x131125), color(0x30205D), color(0x201740)] as CFArray,
    locations: [0.0, 0.25, 0.76, 1.0]
)!
c.drawLinearGradient(
    bg,
    start: CGPoint(x: 420, y: CGFloat(H)),
    end: CGPoint(x: 1380, y: 0),
    options: [.drawsBeforeStartLocation, .drawsAfterEndLocation]
)

// Arcos orbitais sutis inclinados (~28° / 0.49 rad)
c.saveGState()
c.translateBy(x: 900, y: 420)
c.rotate(by: 0.49)
for i in 0..<16 {
    let d = CGFloat(i) * 42
    let isAccent = (i == 9)
    c.setStrokeColor(color(0xB9A5FF, isAccent ? 0.20 : 0.075))
    c.setLineWidth(isAccent ? 5 : 2)
    c.strokeEllipse(in: CGRect(x: -1450 - d, y: -460 - d, width: 2900 + 2 * d, height: 920 + 2 * d))
}
c.restoreGState()

// Wordmark oficial Decisão 162 centralizada mantendo proporção exata (960 × 189 px)
let lw: CGFloat = 960
let aspect = brand.size.width > 0 ? brand.size.height / brand.size.width : (189.0 / 960.0)
let lh = (lw * aspect).rounded()
let wmRect = CGRect(x: (CGFloat(W) - lw) / 2, y: (CGFloat(H) - lh) / 2, width: lw, height: lh)

NSGraphicsContext.saveGraphicsState()
NSGraphicsContext.current = NSGraphicsContext(cgContext: c, flipped: false)
brand.draw(in: wmRect)
NSGraphicsContext.restoreGraphicsState()

let outURL = sharedURL.appendingPathComponent("distribution/store/app-store/app-clip/card-1800x1200.png")
try! fm.createDirectory(at: outURL.deletingLastPathComponent(), withIntermediateDirectories: true)
guard let dest = CGImageDestinationCreateWithURL(outURL as CFURL, UTType.png.identifier as CFString, 1, nil) else {
    fputs("Erro: falha ao criar destino PNG em \(outURL.path)\n", stderr)
    exit(1)
}
CGImageDestinationAddImage(dest, c.makeImage()!, nil)
precondition(CGImageDestinationFinalize(dest), "Falha ao gravar PNG final")
print("Generated \(outURL.path) (\(Int(lw))x\(Int(lh)) wordmark)")
