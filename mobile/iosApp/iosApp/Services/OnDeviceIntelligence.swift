import Foundation
import UIKit
import Vision
import Shared

#if canImport(FoundationModels)
import FoundationModels
#endif

enum SemanticVerdictKind: String, Equatable {
    case likelyDuplicate = "likely_duplicate"
    case sameSiteDifferentPlaque = "same_site_different_plaque"
    case distinct = "distinct"

    var label: String {
        switch self {
        case .likelyDuplicate: return "AI: Likely Duplicate"
        case .sameSiteDifferentPlaque: return "AI: Different Plaque"
        case .distinct: return "AI: Distinct"
        }
    }
}

struct SemanticDuplicateVerdict: Equatable {
    let kind: SemanticVerdictKind
    let reason: String
}

struct PlaqueOcrResult: Equatable {
    let rawText: String
    let suggestedTitle: String
    let suggestedDescription: String
}

#if canImport(FoundationModels)
@available(iOS 26.0, *)
@Generable
private struct GeneratedDuplicateAssessment {
    @Guide(description: "One of: likely_duplicate, same_site_different_plaque, or distinct")
    var verdict: String

    @Guide(description: "One concise sentence (under 18 words) explaining why.")
    var reason: String
}

@available(iOS 26.0, *)
@Generable
private struct GeneratedPlaqueCleanup {
    @Guide(description: "The plaque's concise title in normal title case.")
    var title: String

    @Guide(description: "The full plaque inscription cleaned into smooth prose paragraphs without broken line wraps.")
    var description: String
}
#endif

enum OnDeviceIntelligence {
    static var isOnDeviceLlmAvailable: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            return SystemLanguageModel.default.isAvailable
        }
        #endif
        return false
    }

    static func extractPlaqueText(from imageUrl: URL) async throws -> PlaqueOcrResult {
        let image: UIImage
        do {
            image = try await RemoteImageCache.shared.loadImage(from: imageUrl)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            throw NSError(
                domain: "OnDeviceIntelligence",
                code: 2,
                userInfo: [NSLocalizedDescriptionKey: "Could not load photo to scan text."]
            )
        }
        return try await extractPlaqueText(from: image)
    }

    static func extractPlaqueText(from image: UIImage) async throws -> PlaqueOcrResult {
        guard let cgImage = image.cgImage else {
            throw NSError(
                domain: "OnDeviceIntelligence",
                code: 1,
                userInfo: [NSLocalizedDescriptionKey: "Unable to decode photo for text scan."]
            )
        }

        let lines: [String] = try await Task.detached(priority: .userInitiated) {
            try Task.checkCancellation()
            let request = VNRecognizeTextRequest()
            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = true
            request.recognitionLanguages = ["en-US"]

            let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
            try handler.perform([request])
            try Task.checkCancellation()

            let observations = request.results ?? []
            return observations.compactMap { observation in
                observation.topCandidates(1).first?.string
                    .trimmingCharacters(in: .whitespacesAndNewlines)
            }.filter { !$0.isEmpty }
        }.value

        let rawText = lines.joined(separator: "\n")
        let suggestedTitle = lines.first ?? ""
        let bodyLines = lines.count > 1 ? Array(lines.dropFirst()) : lines
        let suggestedDescription = joinPlaqueLines(bodyLines)

        return PlaqueOcrResult(
            rawText: rawText,
            suggestedTitle: suggestedTitle,
            suggestedDescription: suggestedDescription
        )
    }

    static func cleanPlaqueOcrText(_ rawText: String) async -> (title: String, description: String)? {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            guard SystemLanguageModel.default.isAvailable else { return nil }
            let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { return nil }
            do {
                let session = LanguageModelSession(
                    instructions: """
                    You clean up OCR text scanned from Louisiana roadside historical marker plaques.
                    Fix broken line wraps, hyphenated word breaks, and obvious OCR typos without inventing facts.
                    Keep dates, names, and historical facts faithful to the plaque text.
                    """
                )
                let prompt = "Clean up this scanned historical marker plaque text:\n\n\(String(trimmed.prefix(2400)))"
                let response = try await session.respond(to: prompt, generating: GeneratedPlaqueCleanup.self)
                let title = response.content.title.trimmingCharacters(in: .whitespacesAndNewlines)
                let desc = response.content.description.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !desc.isEmpty else { return nil }
                return (title, desc)
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    static func judgeDuplicate(
        nameA: String,
        descriptionA: String,
        ocrTextA: String? = nil,
        nameB: String,
        descriptionB: String,
        distanceMeters: Double
    ) async -> SemanticDuplicateVerdict? {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            guard SystemLanguageModel.default.isAvailable else { return nil }
            let distLabel = DuplicateDetector.shared.formatDistanceShort(meters: distanceMeters)
            let ocrSection: String = {
                if let ocr = ocrTextA?.trimmingCharacters(in: .whitespacesAndNewlines), !ocr.isEmpty {
                    return "\nMarker A scanned photo text: \(String(ocr.prefix(900)))"
                }
                return ""
            }()
            do {
                let session = LanguageModelSession(
                    instructions: """
                    You help moderators detect duplicate Louisiana historical markers.
                    Submitters sometimes write brief or incomplete descriptions, so prioritize matching historical subjects/events and any scanned photo text.
                    Remember that historic districts, courthouses, and plantations often have multiple distinct plaques standing near each other.
                    Classify strictly as:
                    - likely_duplicate: both entries refer to the same physical historical plaque/marker.
                    - same_site_different_plaque: near the same place, but clearly different historical plaques/subjects.
                    - distinct: unrelated markers.
                    """
                )
                let prompt = """
                Distance apart: \(distLabel)

                Marker A title: \(nameA)
                Marker A description: \(String(descriptionA.prefix(900)))\(ocrSection)

                Marker B title: \(nameB)
                Marker B description: \(String(descriptionB.prefix(900)))
                """
                let response = try await session.respond(to: prompt, generating: GeneratedDuplicateAssessment.self)
                let normalized = response.content.verdict.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                guard let kind = SemanticVerdictKind(rawValue: normalized) else {
                    return nil
                }
                let reason = response.content.reason.trimmingCharacters(in: .whitespacesAndNewlines)
                return SemanticDuplicateVerdict(kind: kind, reason: reason)
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    private static func joinPlaqueLines(_ lines: [String]) -> String {
        var result = ""
        for line in lines {
            if result.isEmpty {
                result = line
            } else if result.hasSuffix("-") {
                result.removeLast()
                result += line
            } else {
                result += " " + line
            }
        }
        return result
    }
}
