import CoreLocation
import Foundation
import Shared

@MainActor
final class LocationManager: NSObject, ObservableObject {
    @Published var currentLocation: UserLocationDto? = nil
    @Published var authorizationStatus: CLAuthorizationStatus

    private let manager = CLLocationManager()
    private var freshTimeout: Task<Void, Never>?
    @Published private(set) var freshSince: Date?
    private var isWatching = false
    private var oneShotCallbacks: [(UserLocationDto) -> Void] = []

    var permissionGranted: Bool {
        authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways
    }

    override init() {
        self.authorizationStatus = manager.authorizationStatus
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        manager.distanceFilter = Double(Locations.shared.LOCATION_WATCH_DISTANCE_METERS)
    }

    func requestPermissionIfNeeded() {
        if manager.authorizationStatus == .notDetermined {
            manager.requestWhenInUseAuthorization()
        }
    }

    func requestOneShotLocation(forceFresh: Bool = false, completion: ((UserLocationDto) -> Void)? = nil) {
        if forceFresh { freshSince = Date() }
        if let completion {
            oneShotCallbacks.append(completion)
        }
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            if freshSince != nil {
                startFreshUpdates()
                return
            }
            if !forceFresh, let existing = manager.location {
                let dto = UserLocationDto(
                    latitude: existing.coordinate.latitude,
                    longitude: existing.coordinate.longitude
                )
                currentLocation = dto
                flushOneShotCallbacks(with: dto)
            }
            if !isWatching { manager.requestLocation() }
        default:
            cancelOneShotLocation()
        }
    }

    private func startFreshUpdates() {
        freshTimeout?.cancel()
        manager.stopUpdatingLocation()
        manager.distanceFilter = kCLDistanceFilterNone
        manager.startUpdatingLocation()
        freshTimeout = Task { [weak self] in
            try? await Task.sleep(for: .seconds(1))
            guard !Task.isCancelled, let self else { return }
            if let fix = manager.location {
                currentLocation = UserLocationDto(latitude: fix.coordinate.latitude, longitude: fix.coordinate.longitude)
            }
            if let currentLocation {
                flushOneShotCallbacks(with: currentLocation)
            } else {
                cancelOneShotLocation()
            }
        }
    }

    func cancelOneShotLocation() {
        oneShotCallbacks.removeAll()
        freshSince = nil
        freshTimeout?.cancel()
        freshTimeout = nil
        manager.distanceFilter = Double(Locations.shared.LOCATION_WATCH_DISTANCE_METERS)
        if !isWatching { manager.stopUpdatingLocation() }
    }

    func startWatchingLocation() {
        isWatching = true
        guard freshTimeout == nil else { return }
        manager.distanceFilter = Double(Locations.shared.LOCATION_WATCH_DISTANCE_METERS)
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            manager.startUpdatingLocation()
        default:
            break
        }
    }

    func stopWatchingLocation() {
        isWatching = false
        if freshTimeout == nil { manager.stopUpdatingLocation() }
    }

    private func flushOneShotCallbacks(with location: UserLocationDto) {
        let callbacks = oneShotCallbacks
        cancelOneShotLocation()
        for callback in callbacks {
            callback(location)
        }
    }
}

extension LocationManager: CLLocationManagerDelegate {
    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.authorizationStatus = status
            if status == .denied || status == .restricted { self.cancelOneShotLocation() }
            if status == .authorizedWhenInUse || status == .authorizedAlways {
                if self.freshSince != nil {
                    self.startFreshUpdates()
                    return
                }
                if !self.isWatching && !self.oneShotCallbacks.isEmpty {
                    self.manager.requestLocation()
                }
                if self.isWatching {
                    self.manager.startUpdatingLocation()
                }
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let latest = locations.last else { return }
        let dto = UserLocationDto(
            latitude: latest.coordinate.latitude,
            longitude: latest.coordinate.longitude
        )
        Task { @MainActor [weak self] in
            guard let self else { return }
            if let since = self.freshSince, latest.timestamp < since { return }
            self.currentLocation = dto
            self.flushOneShotCallbacks(with: dto)
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let fallback = manager.location.map {
            UserLocationDto(latitude: $0.coordinate.latitude, longitude: $0.coordinate.longitude)
        }
        Task { @MainActor [weak self] in
            guard let self else { return }
            guard self.freshTimeout == nil else { return }
            if let fallback, !self.oneShotCallbacks.isEmpty {
                self.currentLocation = fallback
                self.flushOneShotCallbacks(with: fallback)
            } else {
                self.oneShotCallbacks.removeAll()
            }
        }
    }
}
