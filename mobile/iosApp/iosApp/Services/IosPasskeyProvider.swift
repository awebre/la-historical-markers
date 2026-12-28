import AuthenticationServices
import Foundation
import UIKit

enum PasskeyProviderError: LocalizedError {
    case cancelled
    case invalidOptions(String)
    case missingPresentationWindow
    case missingAttestationObject
    case unexpectedCredential
    case encodingFailed
    case authorizationFailed(String)

    var isCancellation: Bool {
        if case .cancelled = self { return true }
        return false
    }

    var errorDescription: String? {
        switch self {
        case .cancelled:
            return "Passkey prompt was cancelled."
        case .invalidOptions(let detail):
            return "Invalid passkey options: \(detail)"
        case .missingPresentationWindow:
            return "Unable to find an active window to present passkey authentication."
        case .missingAttestationObject:
            return "Passkey registration did not return an attestation object."
        case .unexpectedCredential:
            return "Received an unexpected credential type from Authentication Services."
        case .encodingFailed:
            return "Failed to encode passkey credential payload."
        case .authorizationFailed(let detail):
            return detail
        }
    }
}

@MainActor
final class IosPasskeyProvider {
    static let shared = IosPasskeyProvider()

    private var activeSession: PasskeySessionDelegate?

    private init() {}

    static var defaultDeviceLabel: String {
        let name = UIDevice.current.name.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? UIDevice.current.model : name
    }

    func register(optionsJson: String) async throws -> String {
        let root = try parseJsonObject(optionsJson)

        guard
            let rp = root["rp"] as? [String: Any],
            let rpId = rp["id"] as? String,
            !rpId.isEmpty
        else {
            throw PasskeyProviderError.invalidOptions("Missing rp.id")
        }

        guard
            let challengeString = root["challenge"] as? String,
            let challengeData = Self.base64UrlDecode(challengeString)
        else {
            throw PasskeyProviderError.invalidOptions("Missing or invalid challenge")
        }

        guard
            let user = root["user"] as? [String: Any],
            let userIdString = user["id"] as? String,
            let userIdData = Self.base64UrlDecode(userIdString),
            let userName = user["name"] as? String
        else {
            throw PasskeyProviderError.invalidOptions("Missing or invalid user fields")
        }

        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: rpId)
        let request = provider.createCredentialRegistrationRequest(
            challenge: challengeData,
            name: userName,
            userID: userIdData
        )

        if let authSelection = root["authenticatorSelection"] as? [String: Any],
           let uv = authSelection["userVerification"] as? String {
            request.userVerificationPreference = Self.mapUserVerification(uv)
        }

        if let attestation = root["attestation"] as? String {
            request.attestationPreference = Self.mapAttestation(attestation)
        }

        if #available(iOS 17.4, *),
           let excludeList = root["excludeCredentials"] as? [[String: Any]] {
            let descriptors = excludeList.compactMap { entry -> ASAuthorizationPlatformPublicKeyCredentialDescriptor? in
                guard let idStr = entry["id"] as? String,
                      let idData = Self.base64UrlDecode(idStr) else {
                    return nil
                }
                return ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: idData)
            }
            if !descriptors.isEmpty {
                request.excludedCredentials = descriptors
            }
        }

        let authorization = try await perform(request: request)
        guard let registration = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialRegistration else {
            throw PasskeyProviderError.unexpectedCredential
        }
        guard let attestationObject = registration.rawAttestationObject else {
            throw PasskeyProviderError.missingAttestationObject
        }

        let credentialId = Self.base64UrlEncode(registration.credentialID)
        let payload: [String: Any] = [
            "id": credentialId,
            "rawId": credentialId,
            "type": "public-key",
            "authenticatorAttachment": "platform",
            "response": [
                "clientDataJSON": Self.base64UrlEncode(registration.rawClientDataJSON),
                "attestationObject": Self.base64UrlEncode(attestationObject),
                "transports": ["internal"],
            ],
            "clientExtensionResults": [String: Any](),
        ]
        return try encodeJsonObject(payload)
    }

    func authenticate(optionsJson: String) async throws -> String {
        let root = try parseJsonObject(optionsJson)

        let rpId: String? = (root["rpId"] as? String)
            ?? ((root["rp"] as? [String: Any])?["id"] as? String)
        guard let rpId, !rpId.isEmpty else {
            throw PasskeyProviderError.invalidOptions("Missing rpId")
        }

        guard
            let challengeString = root["challenge"] as? String,
            let challengeData = Self.base64UrlDecode(challengeString)
        else {
            throw PasskeyProviderError.invalidOptions("Missing or invalid challenge")
        }

        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: rpId)
        let request = provider.createCredentialAssertionRequest(challenge: challengeData)

        if let allowList = root["allowCredentials"] as? [[String: Any]] {
            let descriptors = allowList.compactMap { entry -> ASAuthorizationPlatformPublicKeyCredentialDescriptor? in
                guard let idStr = entry["id"] as? String,
                      let idData = Self.base64UrlDecode(idStr) else {
                    return nil
                }
                return ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: idData)
            }
            if !descriptors.isEmpty {
                request.allowedCredentials = descriptors
            }
        }

        if let uv = root["userVerification"] as? String {
            request.userVerificationPreference = Self.mapUserVerification(uv)
        }

        let authorization = try await perform(request: request)
        guard let assertion = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialAssertion else {
            throw PasskeyProviderError.unexpectedCredential
        }

        let credentialId = Self.base64UrlEncode(assertion.credentialID)
        var responseDict: [String: Any] = [
            "clientDataJSON": Self.base64UrlEncode(assertion.rawClientDataJSON),
            "authenticatorData": Self.base64UrlEncode(assertion.rawAuthenticatorData),
            "signature": Self.base64UrlEncode(assertion.signature),
        ]
        if let userId = assertion.userID, !userId.isEmpty {
            responseDict["userHandle"] = Self.base64UrlEncode(userId)
        } else {
            responseDict["userHandle"] = NSNull()
        }

        let payload: [String: Any] = [
            "id": credentialId,
            "rawId": credentialId,
            "type": "public-key",
            "authenticatorAttachment": "platform",
            "response": responseDict,
            "clientExtensionResults": [String: Any](),
        ]
        return try encodeJsonObject(payload)
    }

    private func perform(request: ASAuthorizationRequest) async throws -> ASAuthorization {
        guard let window = Self.activePresentationWindow() else {
            throw PasskeyProviderError.missingPresentationWindow
        }

        return try await withCheckedThrowingContinuation { continuation in
            let delegate = PasskeySessionDelegate(anchor: window) { [weak self] result in
                self?.activeSession = nil
                continuation.resume(with: result)
            }
            self.activeSession = delegate

            let controller = ASAuthorizationController(authorizationRequests: [request])
            controller.delegate = delegate
            controller.presentationContextProvider = delegate
            controller.performRequests()
        }
    }

    private func parseJsonObject(_ raw: String) throws -> [String: Any] {
        guard let data = raw.data(using: .utf8),
              let parsed = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw PasskeyProviderError.invalidOptions("Expected JSON object")
        }
        return parsed
    }

    private func encodeJsonObject(_ dict: [String: Any]) throws -> String {
        let data = try JSONSerialization.data(withJSONObject: dict, options: [.withoutEscapingSlashes])
        guard let json = String(data: data, encoding: .utf8) else {
            throw PasskeyProviderError.encodingFailed
        }
        return json
    }

    private static func mapUserVerification(_ raw: String) -> ASAuthorizationPublicKeyCredentialUserVerificationPreference {
        switch raw.lowercased() {
        case "required": return .required
        case "discouraged": return .discouraged
        default: return .preferred
        }
    }

    private static func mapAttestation(_ raw: String) -> ASAuthorizationPublicKeyCredentialAttestationKind {
        switch raw.lowercased() {
        case "direct": return .direct
        case "indirect": return .indirect
        case "enterprise": return .enterprise
        default: return .none
        }
    }

    private static func activePresentationWindow() -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
        let foregroundScene = scenes.first { $0.activationState == .foregroundActive }
            ?? scenes.first { $0.activationState == .foregroundInactive }
            ?? scenes.first
        return foregroundScene?.windows.first(where: \.isKeyWindow)
            ?? foregroundScene?.windows.first
    }

    static func base64UrlEncode(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    static func base64UrlDecode(_ input: String) -> Data? {
        var base64 = input
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder == 2 {
            base64 += "=="
        } else if remainder == 3 {
            base64 += "="
        } else if remainder == 1 {
            return nil
        }
        return Data(base64Encoded: base64)
    }
}

private final class PasskeySessionDelegate: NSObject,
    ASAuthorizationControllerDelegate,
    ASAuthorizationControllerPresentationContextProviding {
    private let anchor: UIWindow
    private var completion: ((Result<ASAuthorization, Error>) -> Void)?

    init(anchor: UIWindow, completion: @escaping (Result<ASAuthorization, Error>) -> Void) {
        self.anchor = anchor
        self.completion = completion
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        anchor
    }

    func authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithAuthorization authorization: ASAuthorization
    ) {
        finish(.success(authorization))
    }

    func authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithError error: Error
    ) {
        if let authError = error as? ASAuthorizationError, authError.code == .canceled {
            finish(.failure(PasskeyProviderError.cancelled))
            return
        }
        let nsError = error as NSError
        if nsError.domain == ASAuthorizationError.errorDomain,
           nsError.code == ASAuthorizationError.canceled.rawValue {
            finish(.failure(PasskeyProviderError.cancelled))
            return
        }
        finish(.failure(PasskeyProviderError.authorizationFailed(error.localizedDescription)))
    }

    private func finish(_ result: Result<ASAuthorization, Error>) {
        guard let handler = completion else { return }
        completion = nil
        handler(result)
    }
}
