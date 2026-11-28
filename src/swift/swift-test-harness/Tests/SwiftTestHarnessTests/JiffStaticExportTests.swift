import Foundation
import JiffStatic
import Testing

@Suite("JiffStatic Swift Export Tests")
struct JiffStaticExportTests {
    @Test("expandGet emits static TimeZone tokens for bundled IANA zones")
    func expandsBundledTimeZones() throws {
        let ny = expandGet(input: "\"america/new_york\"")
        #expect(ny.isSuccess)
        #expect(ny.error == nil)
        let source = try #require(ny.source)
        #expect(source.contains("TzifStatic"))
        #expect(source.contains("\"America/New_York\""))
        #expect(source.contains("PosixTimeZone"))
        #expect(source.contains("\"EST\""))
        #expect(source.contains("\"EDT\""))

        let zurich = expandGet(input: "\"Europe/Zurich\",")
        #expect(zurich.isSuccess)
        #expect(zurich.source?.contains("\"Europe/Zurich\"") == true)

        let honolulu = expandGet(input: "\"Pacific/Honolulu\"")
        #expect(honolulu.isSuccess)
        #expect(honolulu.source?.contains("\"Pacific/Honolulu\"") == true)
        #expect(honolulu.source?.contains("\"HST\"") == true)
    }

    @Test("expandInclude loads V1 TZif files by zoneinfo path and explicit identifier")
    func expandsIncludedTzifFiles() throws {
        let fm = FileManager.default
        let rootDir = fm.temporaryDirectory.appendingPathComponent("jiff-static-swift-\(UUID().uuidString)")
        let zoneinfoDir = rootDir.appendingPathComponent("zoneinfo/Custom")
        try fm.createDirectory(at: zoneinfoDir, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: rootDir) }

        let tzifData = Self.minimalUtcTzifV1()
        let autoFile = zoneinfoDir.appendingPathComponent("UTC")
        try tzifData.write(to: autoFile)

        let autoPathLiteral = "\"\(autoFile.path.replacingOccurrences(of: "\\", with: "\\\\"))\""
        let autoResult = expandInclude(input: autoPathLiteral)
        #expect(autoResult.isSuccess)
        #expect(autoResult.error == nil)
        #expect(autoResult.source?.contains("\"Custom/UTC\"") == true)

        let customFile = rootDir.appendingPathComponent("raw-utc.tzif")
        try tzifData.write(to: customFile)
        let explicitInput = "\"\(customFile.path.replacingOccurrences(of: "\\", with: "\\\\"))\", \"Etc/UTC\","
        let explicitResult = expandInclude(input: explicitInput)
        #expect(explicitResult.isSuccess)
        #expect(explicitResult.error == nil)
        #expect(explicitResult.source?.contains("\"Etc/UTC\"") == true)
    }

    @Test("expandGet and expandInclude return concrete diagnostics on invalid inputs")
    func reportsDiagnostics() {
        let missingZone = expandGet(input: "\"Invalid/No_Such_Zone\"")
        #expect(!missingZone.isSuccess)
        #expect(missingZone.source == nil)
        #expect(missingZone.error?.contains("could not find time zone") == true)

        let noZoneinfo = expandInclude(input: "\"/nonexistent/custom.tzif\"")
        #expect(!noZoneinfo.isSuccess)
        #expect(noZoneinfo.source == nil)
        #expect(noZoneinfo.error?.contains("zoneinfo") == true)

        let missingFile = expandInclude(input: "\"/nonexistent/zoneinfo/UTC\"")
        #expect(!missingFile.isSuccess)
        #expect(missingFile.source == nil)
        #expect(missingFile.error?.contains("failed to read") == true)

        let nonString = expandGet(input: "123")
        #expect(!nonString.isSuccess)
        #expect(nonString.source == nil)
        #expect(nonString.error?.isEmpty == false)
    }

    private static func minimalUtcTzifV1() -> Data {
        var bytes: [UInt8] = [0x54, 0x5A, 0x69, 0x66] // "TZif"
        bytes.append(0x00) // version 1 (NUL)
        bytes.append(contentsOf: [UInt8](repeating: 0, count: 15)) // reserved
        bytes.append(contentsOf: [0, 0, 0, 0]) // tzh_ttisutcnt = 0
        bytes.append(contentsOf: [0, 0, 0, 0]) // tzh_ttisstdcnt = 0
        bytes.append(contentsOf: [0, 0, 0, 0]) // tzh_leapcnt = 0
        bytes.append(contentsOf: [0, 0, 0, 0]) // tzh_timecnt = 0
        bytes.append(contentsOf: [0, 0, 0, 1]) // tzh_typecnt = 1
        bytes.append(contentsOf: [0, 0, 0, 4]) // tzh_charcnt = 4 ("UTC\0")
        // 1 local time type record (6 bytes): offset = 0, is_dst = 0, desig_idx = 0
        bytes.append(contentsOf: [0, 0, 0, 0, 0, 0])
        // designation bytes: "UTC\0"
        bytes.append(contentsOf: [0x55, 0x54, 0x43, 0x00])
        return Data(bytes)
    }
}
