package com.austinwebre.lahistoricalmarkers

import com.austinwebre.lahistoricalmarkers.auth.AuthSessionManager
import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.network.AuthApiClient
import com.austinwebre.lahistoricalmarkers.network.MarkersApiClient
import com.austinwebre.lahistoricalmarkers.network.ModerationApiClient
import com.austinwebre.lahistoricalmarkers.storage.DraftMarkersRepository
import com.austinwebre.lahistoricalmarkers.storage.InMemorySecureTokenStorage
import com.austinwebre.lahistoricalmarkers.storage.KeyValueStore
import com.austinwebre.lahistoricalmarkers.storage.PushPreferencesRepository
import com.austinwebre.lahistoricalmarkers.storage.SavedMarkersRepository
import com.austinwebre.lahistoricalmarkers.storage.SecureTokenStorage
import com.austinwebre.lahistoricalmarkers.storage.TermsRepository

class AppContainer(
    val config: AppConfig,
    store: KeyValueStore,
    secureStorage: SecureTokenStorage = InMemorySecureTokenStorage(),
) {
    constructor(
        config: AppConfig,
        store: KeyValueStore,
    ) : this(
        config = config,
        store = store,
        secureStorage = InMemorySecureTokenStorage(),
    )

    val api: MarkersApiClient = MarkersApiClient(config)
    val authApi: AuthApiClient = AuthApiClient(
        config = config,
        client = api.httpClient,
        ownsClient = false,
    )
    val authSession: AuthSessionManager = AuthSessionManager(
        authApi = authApi,
        storage = secureStorage,
    )
    val moderationApi: ModerationApiClient = ModerationApiClient(
        config = config,
        authSession = authSession,
        client = api.httpClient,
        ownsClient = false,
    )
    val termsRepository: TermsRepository = TermsRepository(store)
    val savedMarkersRepository: SavedMarkersRepository = SavedMarkersRepository(store)
    val draftMarkersRepository: DraftMarkersRepository = DraftMarkersRepository(store)
    val pushPreferencesRepository: PushPreferencesRepository = PushPreferencesRepository(store)
}
