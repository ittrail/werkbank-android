// Malt den Text von der Standardeingabe als QR-Code: swift qr.swift <ziel.png>. Auf dem Mac, ohne Netz; der Text wird nirgends ausgegeben.
import AppKit
import CoreImage

let text = FileHandle.standardInput.readDataToEndOfFile()
let f = CIFilter(name: "CIQRCodeGenerator")!; f.setValue(text, forKey: "inputMessage"); f.setValue("M", forKey: "inputCorrectionLevel")
let code = f.outputImage!, side = 1024, k = floor(Double(side - 160) / code.extent.width), inner = k * code.extent.width, at = (Double(side) - inner) / 2
let g = CGContext(data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
g.setFillColor(.white); g.fill(CGRect(x: 0, y: 0, width: side, height: side)); g.interpolationQuality = .none
g.draw(CIContext().createCGImage(code, from: code.extent)!, in: CGRect(x: at, y: at, width: inner, height: inner))
try NSBitmapImageRep(cgImage: g.makeImage()!).representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: CommandLine.arguments[1]))
