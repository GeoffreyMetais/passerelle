import Foundation

/// Generates valid, self-contained uncompressed RGB PNG byte payloads in pure Swift
/// so demo photo thumbnails and full-screen previews render natively without network fetches.
internal enum DemoImageGenerator {
    enum Scene: String, CaseIterable, Sendable {
        case alps = "ALPS"
        case serverRack = "SERVER_RACK"
        case architectureBoard = "ARCHITECTURE_BOARD"
    }

    private struct RgbPixel {
        let red: UInt8
        let green: UInt8
        let blue: UInt8

        init(_ red: UInt8, _ green: UInt8, _ blue: UInt8) {
            self.red = red
            self.green = green
            self.blue = blue
        }
    }

    static func generatePng(
        scene: Scene,
        width: Int = 160,
        height: Int = 104
    ) -> Data {
        var raw = Data(count: height * (1 + width * 3))
        var offset = 0
        for y in 0..<height {
            raw[offset] = 0 // Filter type 0 (None)
            offset += 1
            let ny = Double(y) / Double(max(height - 1, 1))
            for x in 0..<width {
                let nx = Double(x) / Double(max(width - 1, 1))
                let pixel = pixelColor(scene: scene, nx: nx, ny: ny)
                raw[offset] = pixel.red
                raw[offset + 1] = pixel.green
                raw[offset + 2] = pixel.blue
                offset += 3
            }
        }
        return encodePngRgb(width: width, height: height, rawScanlines: raw)
    }

    private static func pixelColor(scene: Scene, nx: Double, ny: Double) -> RgbPixel {
        switch scene {
        case .alps:
            let ridge1 = 0.52 + 0.16 * sin(nx * 6.5)
            let ridge2 = 0.66 + 0.11 * cos(nx * 9.0 + 1.2)
            let sunDist = hypot(nx - 0.78, ny - 0.24)
            if sunDist < 0.085 {
                return RgbPixel(255, 241, 186)
            } else if ny < ridge1 {
                let t = min(max(ny / 0.65, 0), 1)
                return lerpRgb(RgbPixel(30, 86, 174), RgbPixel(162, 206, 248), t)
            } else if ny < ridge2 {
                let snow = (ny - ridge1) < 0.055 && (0.12...0.88).contains(nx)
                return snow
                    ? RgbPixel(236, 244, 255)
                    : lerpRgb(RgbPixel(64, 96, 138), RgbPixel(41, 66, 98), ny)
            } else {
                let t = min(max((ny - ridge2) / 0.35, 0), 1)
                return lerpRgb(RgbPixel(34, 88, 76), RgbPixel(18, 49, 48), t)
            }

        case .serverRack:
            let bg = lerpRgb(RgbPixel(15, 23, 42), RgbPixel(28, 39, 64), ny)
            let inCabinet = (0.16...0.84).contains(nx) && (0.12...0.88).contains(ny)
            if !inCabinet {
                return bg
            }
            let slot = Int((ny - 0.12) / 0.15)
            let slotLocalY = ((ny - 0.12).truncatingRemainder(dividingBy: 0.15)) / 0.15
            if slotLocalY < 0.15 || slotLocalY > 0.85 {
                return RgbPixel(12, 18, 32)
            } else if (0.22...0.25).contains(nx) && (0.35...0.65).contains(slotLocalY) {
                return slot.isMultiple(of: 2) ? RgbPixel(52, 211, 153) : RgbPixel(56, 189, 248)
            } else if (0.28...0.30).contains(nx) && (0.35...0.65).contains(slotLocalY) {
                return RgbPixel(96, 165, 250)
            } else {
                return RgbPixel(43, 56, 82)
            }

        case .architectureBoard:
            let gridX = Int(nx * 20).isMultiple(of: 2) && (nx * 20 - Double(Int(nx * 20))) < 0.06
            let gridY = Int(ny * 13).isMultiple(of: 2) && (ny * 13 - Double(Int(ny * 13))) < 0.06
            let grid = gridX || gridY
            let inLeftBox = (0.10...0.34).contains(nx) && (0.28...0.68).contains(ny)
            let inCenterBox = (0.40...0.62).contains(nx) && (0.22...0.74).contains(ny)
            let inRightBox = (0.68...0.90).contains(nx) && (0.30...0.66).contains(ny)
            let onConnector = (0.47...0.51).contains(ny) && ((0.34...0.40).contains(nx) || (0.62...0.68).contains(nx))
            if inLeftBox {
                return RgbPixel(29, 78, 216)
            } else if inCenterBox {
                return RgbPixel(15, 118, 110)
            } else if inRightBox {
                return RgbPixel(124, 58, 237)
            } else if onConnector {
                return RgbPixel(100, 116, 139)
            } else if grid {
                return RgbPixel(226, 234, 248)
            } else {
                return RgbPixel(245, 248, 255)
            }
        }
    }

    private static func lerpRgb(
        _ first: RgbPixel,
        _ second: RgbPixel,
        _ factor: Double
    ) -> RgbPixel {
        let clamped = min(max(factor, 0), 1)
        let red = UInt8(Double(first.red) + (Double(second.red) - Double(first.red)) * clamped)
        let green = UInt8(Double(first.green) + (Double(second.green) - Double(first.green)) * clamped)
        let blue = UInt8(Double(first.blue) + (Double(second.blue) - Double(first.blue)) * clamped)
        return RgbPixel(red, green, blue)
    }

    private static func encodePngRgb(width: Int, height: Int, rawScanlines: Data) -> Data {
        let signature = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
        var ihdrData = Data(count: 13)
        writeUInt32BE(UInt32(width), to: &ihdrData, offset: 0)
        writeUInt32BE(UInt32(height), to: &ihdrData, offset: 4)
        ihdrData[8] = 8 // bit depth
        ihdrData[9] = 2 // Truecolor RGB
        ihdrData[10] = 0
        ihdrData[11] = 0
        ihdrData[12] = 0

        let zlibData = wrapZlibStored(rawScanlines)
        let ihdr = makeChunk(type: "IHDR", data: ihdrData)
        let idat = makeChunk(type: "IDAT", data: zlibData)
        let iend = makeChunk(type: "IEND", data: Data())

        var result = Data()
        result.append(signature)
        result.append(ihdr)
        result.append(idat)
        result.append(iend)
        return result
    }

    private static func wrapZlibStored(_ data: Data) -> Data {
        let maxBlock = 65_535
        let blockCount = max((data.count + maxBlock - 1) / maxBlock, 1)
        var out = Data(count: 2 + data.count + blockCount * 5 + 4)
        var pos = 0
        out[pos] = 0x78
        out[pos + 1] = 0x01
        pos += 2

        var offset = 0
        for index in 0..<blockCount {
            let len = min(maxBlock, data.count - offset)
            let isFinal = (index == blockCount - 1)
            out[pos] = isFinal ? 1 : 0
            out[pos + 1] = UInt8(len & 0xFF)
            out[pos + 2] = UInt8((len >> 8) & 0xFF)
            let nlen = (~len) & 0xFFFF
            out[pos + 3] = UInt8(nlen & 0xFF)
            out[pos + 4] = UInt8((nlen >> 8) & 0xFF)
            pos += 5
            if len > 0 {
                out.replaceSubrange(pos..<(pos + len), with: data[offset..<(offset + len)])
                pos += len
                offset += len
            }
        }

        let adler = adler32(data)
        writeUInt32BE(adler, to: &out, offset: pos)
        return out
    }

    private static func makeChunk(type: String, data: Data) -> Data {
        let typeBytes = Data(type.utf8)
        var chunk = Data(count: 4 + 4 + data.count + 4)
        writeUInt32BE(UInt32(data.count), to: &chunk, offset: 0)
        chunk.replaceSubrange(4..<8, with: typeBytes)
        if !data.isEmpty {
            chunk.replaceSubrange(8..<(8 + data.count), with: data)
        }
        let crc = crc32(chunk[4..<(8 + data.count)])
        writeUInt32BE(crc, to: &chunk, offset: 8 + data.count)
        return chunk
    }

    private static func writeUInt32BE(_ value: UInt32, to buffer: inout Data, offset: Int) {
        buffer[offset] = UInt8((value >> 24) & 0xFF)
        buffer[offset + 1] = UInt8((value >> 16) & 0xFF)
        buffer[offset + 2] = UInt8((value >> 8) & 0xFF)
        buffer[offset + 3] = UInt8(value & 0xFF)
    }

    private static func adler32(_ data: Data) -> UInt32 {
        var a: UInt32 = 1
        var b: UInt32 = 0
        for byte in data {
            a = (a + UInt32(byte)) % 65_521
            b = (b + a) % 65_521
        }
        return (b << 16) | a
    }

    private static let crcTable: [UInt32] = (0..<256).map { entry in
        var c = UInt32(entry)
        for _ in 0..<8 {
            if (c & 1) != 0 {
                c = 3_988_292_384 ^ (c >> 1)
            } else {
                c >>= 1
            }
        }
        return c
    }

    private static func crc32(_ slice: Data.SubSequence) -> UInt32 {
        var c: UInt32 = 4_294_967_295
        for byte in slice {
            let idx = Int((c ^ UInt32(byte)) & 0xFF)
            c = crcTable[idx] ^ (c >> 8)
        }
        return c ^ 4_294_967_295
    }
}
