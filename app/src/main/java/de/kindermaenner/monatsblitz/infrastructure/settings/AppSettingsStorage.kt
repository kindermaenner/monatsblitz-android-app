package de.kindermaenner.monatsblitz.infrastructure.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.kindermaenner.monatsblitz.domain.model.ModePreselectionType
import de.kindermaenner.monatsblitz.domain.model.PlayerSortField
import de.kindermaenner.monatsblitz.domain.model.PlayerSortOrder
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

class AppSettingsStorage(private val dataStore: DataStore<Preferences>) : SettingsRepository {

    private val showDetailedSyncIndicatorsKey = booleanPreferencesKey("show_detailed_sync_indicators")
    private val serverUrlKey = stringPreferencesKey("server_url")
    private val apiKeyKey = stringPreferencesKey("api_key")
    private val playerSortFieldKey = stringPreferencesKey("player_sort_field")
    private val playerSortOrderKey = stringPreferencesKey("player_sort_order")
    private val useShortPlayerNamesKey = booleanPreferencesKey("use_short_player_names")
    private val preferRufnameAsShortNameKey = booleanPreferencesKey("prefer_rufname_as_short_name")
    private val autoAdoptOpenTournamentKey = booleanPreferencesKey("auto_adopt_open_tournament")
    private val activePlayersCutoffMonthsKey = intPreferencesKey("active_players_cutoff_months")

    private val modePreselectionTypeKey = stringPreferencesKey("mode_preselection_type")
    private val fixedModeKey = stringPreferencesKey("fixed_mode")
    private val rotationModesKey = stringPreferencesKey("rotation_modes")
    private val standaloneOfflineModeKey = booleanPreferencesKey("standalone_offline_mode")
    private val autoCleanupDumpsKey = booleanPreferencesKey("auto_cleanup_dumps")
    private val dumpRetentionMonthsKey = intPreferencesKey("dump_retention_months")
    private val maintenanceApiKeyKey = stringPreferencesKey("maintenance_api_key")

    @Volatile
    private var cachedServerUrl: String? = null

    @Volatile
    private var cachedApiKey: String? = null

    @Volatile
    private var cachedMaintenanceApiKey: String? = null

    @Volatile
    private var cachedStandaloneOfflineMode: Boolean? = null

    override val showDetailedSyncIndicators: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[showDetailedSyncIndicatorsKey] ?: true
    }

    override val serverUrl: Flow<String> = dataStore.data.map { preferences ->
        val url = preferences[serverUrlKey] ?: ""
        cachedServerUrl = url
        url
    }

    override val apiKey: Flow<String> = dataStore.data.map { preferences ->
        val key = preferences[apiKeyKey] ?: ""
        cachedApiKey = key
        key
    }

    override val maintenanceApiKey: Flow<String> = dataStore.data.map { preferences ->
        val key = preferences[maintenanceApiKeyKey] ?: ""
        cachedMaintenanceApiKey = key
        key
    }

    override val playerSortField: Flow<PlayerSortField> = dataStore.data.map { preferences ->
        val raw = preferences[playerSortFieldKey]
        raw?.let { runCatching { PlayerSortField.valueOf(it) }.getOrNull() } ?: PlayerSortField.FIRST_NAME
    }

    override val playerSortOrder: Flow<PlayerSortOrder> = dataStore.data.map { preferences ->
        val raw = preferences[playerSortOrderKey]
        raw?.let { runCatching { PlayerSortOrder.valueOf(it) }.getOrNull() } ?: PlayerSortOrder.ASCENDING
    }

    override val useShortPlayerNames: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[useShortPlayerNamesKey] ?: true
    }

    override val preferRufnameAsShortName: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[preferRufnameAsShortNameKey] ?: true
    }

    override val autoAdoptOpenTournament: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[autoAdoptOpenTournamentKey] ?: false
    }

    override val activePlayersCutoffMonths: Flow<Int> = dataStore.data.map { preferences ->
        preferences[activePlayersCutoffMonthsKey] ?: 12
    }

    override val modePreselectionType: Flow<ModePreselectionType> = dataStore.data.map { preferences ->
        val raw = preferences[modePreselectionTypeKey]
        raw?.let { runCatching { ModePreselectionType.valueOf(it) }.getOrNull() } ?: ModePreselectionType.NONE
    }

    override val fixedMode: Flow<String> = dataStore.data.map { preferences ->
        preferences[fixedModeKey] ?: ""
    }

    override val rotationModes: Flow<List<String>> = dataStore.data.map { preferences ->
        val raw = preferences[rotationModesKey]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            raw.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    override val standaloneOfflineMode: Flow<Boolean> = dataStore.data.map { preferences ->
        val enabled = preferences[standaloneOfflineModeKey] ?: false
        cachedStandaloneOfflineMode = enabled
        enabled
    }

    override suspend fun setShowDetailedSyncIndicators(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[showDetailedSyncIndicatorsKey] = enabled
        }
    }

    override suspend fun setServerUrl(url: String) {
        cachedServerUrl = url
        dataStore.edit { preferences ->
            preferences[serverUrlKey] = url
        }
    }

    override suspend fun setApiKey(apiKey: String) {
        cachedApiKey = apiKey
        dataStore.edit { preferences ->
            preferences[apiKeyKey] = apiKey
        }
    }

    override suspend fun setMaintenanceApiKey(key: String) {
        cachedMaintenanceApiKey = key
        dataStore.edit { preferences ->
            preferences[maintenanceApiKeyKey] = key
        }
    }

    override suspend fun setPlayerSortField(field: PlayerSortField) {
        dataStore.edit { preferences ->
            preferences[playerSortFieldKey] = field.name
        }
    }

    override suspend fun setPlayerSortOrder(order: PlayerSortOrder) {
        dataStore.edit { preferences ->
            preferences[playerSortOrderKey] = order.name
        }
    }

    override suspend fun setUseShortPlayerNames(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[useShortPlayerNamesKey] = enabled
        }
    }

    override suspend fun setPreferRufnameAsShortName(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[preferRufnameAsShortNameKey] = enabled
        }
    }

    override suspend fun setAutoAdoptOpenTournament(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[autoAdoptOpenTournamentKey] = enabled
        }
    }

    override suspend fun setActivePlayersCutoffMonths(months: Int) {
        dataStore.edit { preferences ->
            preferences[activePlayersCutoffMonthsKey] = months
        }
    }

    override suspend fun setModePreselectionType(type: ModePreselectionType) {
        dataStore.edit { preferences ->
            preferences[modePreselectionTypeKey] = type.name
        }
    }

    override suspend fun setFixedMode(mode: String) {
        dataStore.edit { preferences ->
            preferences[fixedModeKey] = mode
        }
    }

    override suspend fun setRotationModes(modes: List<String>) {
        dataStore.edit { preferences ->
            preferences[rotationModesKey] = modes.joinToString(";")
        }
    }

    override suspend fun setStandaloneOfflineMode(enabled: Boolean) {
        cachedStandaloneOfflineMode = enabled
        dataStore.edit { preferences ->
            preferences[standaloneOfflineModeKey] = enabled
        }
    }

    override val autoCleanupDumps: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[autoCleanupDumpsKey] ?: true
    }

    override val dumpRetentionMonths: Flow<Int> = dataStore.data.map { preferences ->
        preferences[dumpRetentionMonthsKey] ?: 3
    }

    override suspend fun setAutoCleanupDumps(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[autoCleanupDumpsKey] = enabled
        }
    }

    override suspend fun setDumpRetentionMonths(months: Int) {
        dataStore.edit { preferences ->
            preferences[dumpRetentionMonthsKey] = months
        }
    }

    override val isServerConfigured: Flow<Boolean> = combine(serverUrl, apiKey) { url, key ->
        url.isNotBlank() && key.isNotBlank()
    }

    override val isConfigured: Flow<Boolean> = combine(isServerConfigured, standaloneOfflineMode) { serverConfigured, offline ->
        serverConfigured || offline
    }

    override suspend fun isConfigured(): Boolean {
        return isConfigured.first()
    }

    override suspend fun isServerConfigured(): Boolean {
        return isServerConfigured.first()
    }

    fun getServerUrlSync(): String {
        cachedServerUrl?.let { return it }
        return runBlocking {
            val url = dataStore.data.first()[serverUrlKey].orEmpty()
            cachedServerUrl = url
            url
        }
    }

    fun getApiKeySync(): String {
        cachedApiKey?.let { return it }
        return runBlocking {
            val key = dataStore.data.first()[apiKeyKey].orEmpty()
            cachedApiKey = key
            key
        }
    }

    fun isStandaloneOfflineModeSync(): Boolean {
        cachedStandaloneOfflineMode?.let { return it }
        return runBlocking {
            val enabled = dataStore.data.first()[standaloneOfflineModeKey] ?: false
            cachedStandaloneOfflineMode = enabled
            enabled
        }
    }
}
