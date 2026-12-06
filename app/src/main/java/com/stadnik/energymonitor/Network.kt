package com.stadnik.energymonitor

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stadnik.energymonitor.data.EnergyDatabase
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Retrofit
import retrofit2.HttpException
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.io.IOException
import java.net.SocketTimeoutException
import java.text.DateFormat
import java.util.Date

// Моделі даних для обміну з API
data class DemoLogin(
    val email: String,
    val password: String
)

data class DemoToken(
    val token: String,
    val role: String
)

data class StationDto(
    val temperature: Double,
    val pressure: Double,
    val power: Double
)

data class StationStatus(
    val name: String,
    val active: Boolean,
    val wells: Int
)

data class StationCache(
    val data: StationDto,
    val timestamp: Long
)

// Запити до навчального REST API
interface StationApi {

    @POST("login")
    suspend fun login(
        @Body body: DemoLogin
    ): DemoToken

    @GET("station")
    suspend fun station(
        @Query("scenario") scenario: String
    ): StationDto

    @GET("station/status")
    suspend fun status(): StationStatus
}

// Зберігаємо тестовий токен і кеш між запусками
class NetworkStorage(context: Context) {

    private val prefs = context.getSharedPreferences(
        "energy_network",
        Context.MODE_PRIVATE
    )

    private val gson = Gson()

    fun token(): String? =
        prefs.getString("token", null)

    fun role(): String =
        prefs.getString("role", "") ?: ""

    fun saveSession(session: DemoToken) {
        prefs.edit()
            .putString("token", session.token)
            .putString("role", session.role)
            .apply()
    }

    fun saveCache(data: StationDto) {
        val cache = StationCache(
            data,
            System.currentTimeMillis()
        )

        prefs.edit()
            .putString("cache", gson.toJson(cache))
            .apply()
    }

    fun cachedData(): StationCache? {
        return try {
            val json = prefs.getString("cache", null)
                ?: return null

            gson.fromJson(
                json,
                StationCache::class.java
            )
        } catch (e: Exception) {
            Log.e("EnergyNetwork", "Cache error", e)
            null
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}

// Перевіряємо справжній стан мережі пристрою
class NetworkConnection(context: Context) {

    private val manager =
        context.getSystemService(
            Context.CONNECTIVITY_SERVICE
        ) as ConnectivityManager

    fun isConnected(): Boolean {
        val network = manager.activeNetwork
            ?: return false

        val capabilities =
            manager.getNetworkCapabilities(network)
                ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }
}

// Автоматично додаємо токен до запитів
private class TokenInterceptor(
    private val storage: NetworkStorage
) : Interceptor {

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {

        val original = chain.request()
        val token = storage.token()

        val request =
            if (token != null &&
                original.url.encodedPath != "/login"
            ) {
                original.newBuilder()
                    .header(
                        "Authorization",
                        "Bearer $token"
                    )
                    .build()
            } else {
                original
            }

        return chain.proceed(request)
    }
}

// Навчальний сервер. Відповіді створюються локально.
private class DemoApiInterceptor : Interceptor {

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {

        val request = chain.request()
        val scenario =
            request.url.queryParameter("scenario")

        if (scenario == "offline") {
            throw IOException("Simulated offline")
        }

        if (scenario == "timeout") {
            throw SocketTimeoutException(
                "Simulated timeout"
            )
        }

        val gson = Gson()

        val authorization =
            request.header("Authorization")

        val validToken =
            authorization == "Bearer energy-admin-token" ||
                    authorization == "Bearer energy-operator-token"

        val (code, json) = when {

            request.url.encodedPath == "/login" &&
                    request.method == "POST" -> {

                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)

                val login = gson.fromJson(
                    buffer.readUtf8(),
                    DemoLogin::class.java
                )

                when {
                    login.email == "demo@energy.ua" &&
                            login.password == "Energy123" ->

                        200 to gson.toJson(
                            DemoToken(
                                "energy-admin-token",
                                "admin"
                            )
                        )

                    login.email == "operator@energy.ua" &&
                            login.password == "Energy123" ->

                        200 to gson.toJson(
                            DemoToken(
                                "energy-operator-token",
                                "operator"
                            )
                        )

                    else ->
                        401 to """{"error":"Unauthorized"}"""
                }
            }

            !validToken || scenario == "401" ->
                401 to """{"error":"Unauthorized"}"""

            scenario == "500" ->
                500 to """{"error":"Server error"}"""

            request.url.encodedPath == "/station" ->
                200 to gson.toJson(
                    StationDto(168.4, 12.8, 25.6)
                )

            request.url.encodedPath == "/station/status" ->
                200 to gson.toJson(
                    StationStatus(
                        "Геотермальна електростанція",
                        true,
                        4
                    )
                )

            else ->
                404 to """{"error":"Not found"}"""
        }

        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(
                if (code == 200) "OK"
                else "Demo error"
            )
            .body(
                json.toResponseBody(
                    "application/json".toMediaType()
                )
            )
            .build()
    }
}

// Відокремлюємо мережеві запити від репозиторію
class RemoteStationDataSource(
    private val api: StationApi
) {

    suspend fun login(
        email: String,
        password: String
    ) = api.login(DemoLogin(email, password))

    suspend fun fetch(scenario: String) =
        api.station(scenario)

    suspend fun status() =
        api.status()
}

// Репозиторій працює з API та локальним кешем
class StationNetworkRepository(
    private val remote: RemoteStationDataSource,
    private val storage: NetworkStorage
) {

    fun authorized() =
        storage.token() != null

    fun role() =
        storage.role()

    suspend fun authenticate(
        email: String,
        password: String
    ) {
        val session = remote.login(email, password)
        storage.saveSession(session)
    }

    suspend fun fetch(
        scenario: String
    ): StationDto {

        val data = remote.fetch(scenario)
        storage.saveCache(data)

        return data
    }

    suspend fun status() =
        remote.status()

    fun cachedData() =
        storage.cachedData()

    fun logout() {
        storage.clear()
    }
}

// Стан мережевого екрана
data class NetworkUiState(
    val authorized: Boolean = false,
    val loading: Boolean = false,
    val role: String = "",
    val data: StationDto? = null,
    val stationStatus: StationStatus? = null,
    val message: String = "Отримайте тестовий токен",
    val error: Boolean = false,
    val fromCache: Boolean = false,
    val cacheTime: Long? = null,
    val connected: Boolean = false,
    val attempts: Int = 0
)

// Спільний рядок для локальних і мережевих даних
data class CombinedStationRecord(
    val source: String,
    val temperature: Double,
    val pressure: Double,
    val power: Double
)

enum class NetworkSort(val label: String) {
    SOURCE("За джерелом"),
    TEMPERATURE("За температурою"),
    POWER("За потужністю"),
    PRESSURE("За тиском")
}

class StationNetworkViewModel(
    app: Application
) : AndroidViewModel(app) {

    private val storage = NetworkStorage(app)
    private val connection = NetworkConnection(app)

    private val api = Retrofit.Builder()
        .baseUrl("https://energy.example/")
        .client(
            OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .addInterceptor(
                    TokenInterceptor(storage)
                )
                .addInterceptor(
                    DemoApiInterceptor()
                )
                .build()
        )
        .addConverterFactory(
            GsonConverterFactory.create()
        )
        .build()
        .create(StationApi::class.java)

    private val repository =
        StationNetworkRepository(
            RemoteStationDataSource(api),
            storage
        )

    private val savedCache =
        if (repository.authorized())
            repository.cachedData()
        else null

    private val _state = MutableStateFlow(
        NetworkUiState(
            authorized = repository.authorized(),
            role = repository.role(),
            connected = connection.isConnected(),
            data = savedCache?.data,
            fromCache = savedCache != null,
            cacheTime = savedCache?.timestamp,
            message =
                if (savedCache != null)
                    "Дані відновлено з локального кешу"
                else if (repository.authorized())
                    "Тестовий токен відновлено"
                else
                    "Отримайте тестовий токен"
        )
    )

    val state = _state.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _highPower = MutableStateFlow(false)
    val highPower = _highPower.asStateFlow()

    private val _sort =
        MutableStateFlow(NetworkSort.SOURCE)

    val sort = _sort.asStateFlow()

    private var lastScenario = "ok"

    private val localRecords =
        EnergyDatabase.get(app)
            .measurements()
            .observeAll()
            .catch {
                Log.e(
                    "EnergyNetwork",
                    "Local database error",
                    it
                )
                emit(emptyList())
            }

    // Об'єднуємо записи Room і показники API
    val combinedRecords = combine(
        localRecords,
        state,
        query,
        highPower,
        sort
    ) { local, network, search, onlyHigh, order ->

        val records = local.map {
            CombinedStationRecord(
                source = "Room • запис №${it.id}",
                temperature = it.temperature,
                pressure = it.pressure,
                power = it.power
            )
        }.toMutableList()

        network.data?.let {
            records.add(
                CombinedStationRecord(
                    source =
                        if (network.fromCache)
                            "API • кеш"
                        else "API • демо-сервер",
                    temperature = it.temperature,
                    pressure = it.pressure,
                    power = it.power
                )
            )
        }

        val filtered = records.filter {
            val q = search.trim()

            val matches =
                q.isEmpty() ||
                        it.source.contains(q, true) ||
                        it.temperature.toString().contains(q) ||
                        it.pressure.toString().contains(q) ||
                        it.power.toString().contains(q)

            matches && (!onlyHigh || it.power >= 25.0)
        }

        when (order) {
            NetworkSort.SOURCE ->
                filtered.sortedBy { it.source }

            NetworkSort.TEMPERATURE ->
                filtered.sortedByDescending {
                    it.temperature
                }

            NetworkSort.POWER ->
                filtered.sortedByDescending {
                    it.power
                }

            NetworkSort.PRESSURE ->
                filtered.sortedByDescending {
                    it.pressure
                }
        }

    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setHighPower(value: Boolean) {
        _highPower.value = value
    }

    fun setSort(value: NetworkSort) {
        _sort.value = value
    }

    fun checkConnection() {
        _state.value = _state.value.copy(
            connected = connection.isConnected()
        )
    }

    // Обробляємо помилки в одному місці
    private fun execute(
        action: suspend () -> Unit
    ) {
        if (_state.value.loading) return

        _state.value = _state.value.copy(
            loading = true,
            error = false,
            attempts = 0,
            connected = connection.isConnected(),
            message = "Виконується запит…"
        )

        viewModelScope.launch {

            try {
                delay(500)
                action()

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {

                Log.e(
                    "EnergyNetwork",
                    "Request failed",
                    e
                )

                val unauthorized =
                    e is HttpException &&
                            e.code() == 401

                val message = when (e) {

                    is HttpException ->
                        when (e.code()) {
                            401 ->
                                "HTTP 401: потрібна авторизація"

                            500 ->
                                "HTTP 500: помилка сервера"

                            else ->
                                "HTTP ${e.code()}"
                        }

                    is SocketTimeoutException ->
                        "Перевищено час очікування"

                    is IOException ->
                        "Немає мережевого з’єднання"

                    else ->
                        "Не вдалося обробити відповідь"
                }

                val cached =
                    if (unauthorized)
                        null
                    else
                        repository.cachedData()

                if (unauthorized) {
                    repository.logout()
                }

                _state.value = _state.value.copy(
                    authorized = repository.authorized(),
                    role = repository.role(),
                    data = cached?.data,
                    fromCache = cached != null,
                    cacheTime = cached?.timestamp,
                    stationStatus =
                        if (unauthorized) null
                        else _state.value.stationStatus,
                    error = true,
                    message = message +
                            if (cached != null)
                                " • показано кеш"
                            else ""
                )

            } finally {
                _state.value = _state.value.copy(
                    loading = false
                )
            }
        }
    }

    fun login(role: String = "admin") = execute {

        val email =
            if (role == "operator")
                "operator@energy.ua"
            else
                "demo@energy.ua"

        repository.authenticate(
            email,
            "Energy123"
        )

        _state.value = _state.value.copy(
            authorized = true,
            role = repository.role(),
            message = "Тестовий Bearer-токен отримано"
        )
    }

    // Повторюємо запит при тимчасових помилках
    private suspend fun fetchWithRetry(
        scenario: String
    ): StationDto {

        var attempt = 0

        while (true) {

            attempt++

            _state.value = _state.value.copy(
                attempts = attempt
            )

            try {

                return repository.fetch(scenario)

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {

                val retryable =
                    e is IOException ||
                            (e is HttpException &&
                                    e.code() in 500..599)

                if (!retryable || attempt >= 3) {
                    throw e
                }

                Log.w(
                    "EnergyNetwork",
                    "Retry attempt $attempt",
                    e
                )

                _state.value = _state.value.copy(
                    message =
                        "Повторна спроба ${attempt + 1}/3"
                )

                delay(attempt * 700L)
            }
        }
    }

    fun fetch(scenario: String = "ok") {

        if (_state.value.loading) return

        lastScenario = scenario

        execute {

            // Перевіряємо реальну мережу перед звичайним запитом
            if (scenario == "ok" &&
                !connection.isConnected()
            ) {
                throw IOException("Device offline")
            }

            val data = fetchWithRetry(scenario)

            _state.value = _state.value.copy(
                data = data,
                fromCache = false,
                cacheTime =
                    repository.cachedData()?.timestamp,
                message =
                    "HTTP 200 • JSON успішно оброблено"
            )
        }
    }

    // Другий endpoint для інформації про станцію
    fun fetchStatus() = execute {

        if (!connection.isConnected()) {
            throw IOException("Device offline")
        }

        val status = repository.status()

        _state.value = _state.value.copy(
            stationStatus = status,
            message = "HTTP 200 • статус станції отримано"
        )
    }

    fun retry() = fetch(lastScenario)

    fun logout() {

        if (_state.value.loading) return

        repository.logout()

        _state.value = NetworkUiState(
            connected = connection.isConnected()
        )
    }
}

// Екран мережевого моніторингу
@Composable
fun NetworkScreen(vm: StationNetworkViewModel) {

    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val highPower by vm.highPower.collectAsStateWithLifecycle()

    val combined by vm.combinedRecords
        .collectAsStateWithLifecycle()

    var sortExpanded by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(Unit) {
        vm.checkConnection()
    }

    Text(
        "REST API • Retrofit / Gson",
        color = Color(0xFFFFD500)
    )

    Text(
        "Локальна симуляція HTTP. " +
                "Не підключено до реальної станції."
    )

    Text(
        if (state.connected)
            "● Інтернет доступний"
        else
            "● Інтернет відсутній",
        color =
            if (state.connected)
                Color(0xFFA3E635)
            else
                Color(0xFFFF7777)
    )

    OutlinedButton(
        onClick = { vm.checkConnection() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Перевірити підключення")
    }

    Text(
        if (state.authorized)
            "Авторизація: активна"
        else
            "Авторизація: відсутня"
    )

    if (state.authorized) {

        Text(
            "Роль: " +
                    if (state.role == "admin")
                        "Адміністратор"
                    else
                        "Оператор",
            color = Color(0xFFFFD500)
        )
    }

    Button(
        onClick = { vm.login("admin") },
        enabled = !state.loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Отримати токен адміністратора")
    }

    OutlinedButton(
        onClick = { vm.login("operator") },
        enabled = !state.loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Увійти як оператор")
    }

    OutlinedButton(
        onClick = { vm.logout() },
        enabled =
            !state.loading && state.authorized,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Скинути токен")
    }

    HorizontalDivider()

    Button(
        onClick = { vm.fetch() },
        enabled = !state.loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Отримати показники API")
    }

    OutlinedButton(
        onClick = { vm.fetchStatus() },
        enabled = !state.loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Отримати статус станції")
    }

    if (state.loading) {

        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth()
        )
    }

    Text(
        state.message,
        color =
            if (state.error)
                Color(0xFFFF7777)
            else
                Color(0xFFA3E635)
    )

    if (state.attempts > 0) {
        Text(
            "Кількість спроб: ${state.attempts}"
        )
    }

    state.data?.let { data ->

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                Modifier.padding(16.dp),
                verticalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {

                Text(
                    if (state.fromCache)
                        "Локальний кеш"
                    else
                        "Дані навчального API",
                    color = Color(0xFFFFD500)
                )

                Text(
                    "Температура: ${data.temperature} °C"
                )

                Text(
                    "Тиск: ${data.pressure} бар"
                )

                Text(
                    "Потужність: ${data.power} МВт"
                )

                state.cacheTime?.let {

                    Text(
                        "Оновлено: " +
                                DateFormat
                                    .getDateTimeInstance()
                                    .format(Date(it))
                    )
                }
            }
        }
    }

    state.stationStatus?.let { status ->

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                Modifier.padding(16.dp),
                verticalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {

                Text(status.name)

                Text(
                    if (status.active)
                        "Станція активна"
                    else
                        "Станція неактивна"
                )

                Text(
                    "Кількість свердловин: ${status.wells}"
                )
            }
        }
    }

    HorizontalDivider()
    ExternalWeatherCard()

    HorizontalDivider()

    // Тестування помилок доступне адміністратору
    if (state.role == "admin") {

        Text(
            "Тестування помилок",
            color = Color(0xFFFFD500)
        )

        listOf(
            "401" to "HTTP 401",
            "500" to "HTTP 500",
            "offline" to "Немає мережі",
            "timeout" to "Тайм-аут"
        ).forEach { (scenario, label) ->

            OutlinedButton(
                onClick = { vm.fetch(scenario) },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(label)
            }
        }

    } else if (state.role == "operator") {

        Text(
            "Режим оператора: перегляд показників. " +
                    "Тестування помилок недоступне."
        )
    }

    if (state.error) {

        OutlinedButton(
            onClick = { vm.retry() },
            enabled = !state.loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Повторити запит")
        }
    }

    HorizontalDivider()

    Text(
        "Об'єднані дані Room + REST API",
        style = MaterialTheme.typography.titleLarge,
        color = Color(0xFFFFD500)
    )

    OutlinedTextField(
        value = query,
        onValueChange = vm::setQuery,
        label = { Text("Пошук даних") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Box {

        OutlinedButton(
            onClick = { sortExpanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Сортування: ${sort.label}")
        }

        DropdownMenu(
            expanded = sortExpanded,
            onDismissRequest = {
                sortExpanded = false
            }
        ) {

            NetworkSort.entries.forEach { option ->

                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        vm.setSort(option)
                        sortExpanded = false
                    }
                )
            }
        }
    }

    Row(
        verticalAlignment =
            androidx.compose.ui.Alignment.CenterVertically
    ) {

        Checkbox(
            checked = highPower,
            onCheckedChange = vm::setHighPower
        )

        Text("Потужність від 25 МВт")
    }

    TextButton(
        onClick = {
            vm.setQuery("")
            vm.setHighPower(false)
            vm.setSort(NetworkSort.SOURCE)
        }
    ) {
        Text("Скинути фільтри")
    }

    Text("Знайдено записів: ${combined.size}")

    if (combined.isEmpty()) {
        Text("Немає даних за заданими умовами")
    }

    if (combined.isNotEmpty()) {

        Text(
            "Середня потужність: " +
                    "%.2f".format(
                        combined.map { it.power }.average()
                    ) + " МВт"
        )
    }

    combined.forEach { record ->

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                Modifier.padding(16.dp),
                verticalArrangement =
                    Arrangement.spacedBy(6.dp)
            ) {

                Text(
                    record.source,
                    color = Color(0xFFFFD500)
                )

                Text(
                    "Температура: ${record.temperature} °C"
                )

                Text(
                    "Тиск: ${record.pressure} бар"
                )

                Text(
                    "Потужність: ${record.power} МВт"
                )
            }
        }
    }
}

// Зовнішній API погоди, незалежний від навчального сервера станції.
data class WeatherResponse(val current: WeatherCurrent?)
data class WeatherCurrent(
    val time: String?,
    val temperature_2m: Double?,
    val surface_pressure: Double?,
    val wind_speed_10m: Double?
)
interface ExternalWeatherApi {
    @GET("v1/forecast")
    suspend fun current(
        @Query("latitude") latitude: Double = 64.037,
        @Query("longitude") longitude: Double = -21.401,
        @Query("current") fields: String = "temperature_2m,surface_pressure,wind_speed_10m",
        @Query("timezone") timezone: String = "GMT"
    ): WeatherResponse
}
class WeatherRepository(private val api: ExternalWeatherApi) {
    suspend fun fetch(): WeatherCurrent {
        val data = api.current().current ?: throw IOException("Empty response")
        require(data.temperature_2m?.isFinite() == true &&
                data.surface_pressure?.isFinite() == true &&
                data.wind_speed_10m?.isFinite() == true && !data.time.isNullOrBlank())
        return data
    }
}
data class WeatherUiState(
    val data: WeatherCurrent? = null,
    val loading: Boolean = false,
    val error: String? = null
)
class ExternalWeatherViewModel : androidx.lifecycle.ViewModel() {
    private val repository = WeatherRepository(
        Retrofit.Builder().baseUrl("https://api.open-meteo.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build().create(ExternalWeatherApi::class.java)
    )
    private val _weather = MutableStateFlow(WeatherUiState())
    val weather = _weather.asStateFlow()
    fun refresh() {
        if (_weather.value.loading) return
        _weather.value = _weather.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                _weather.value = WeatherUiState(data = repository.fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("EnergyWeather", "External API error", e)
                _weather.value = _weather.value.copy(loading = false,
                    error = "Не вдалося отримати дані. Перевірте інтернет та повторіть запит.")
            } finally {
                _weather.value = _weather.value.copy(loading = false)
            }
        }
    }
}
@Composable
private fun ExternalWeatherCard(vm: ExternalWeatherViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val state by vm.weather.collectAsStateWithLifecycle()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Зовнішній REST API • Open-Meteo", color = Color(0xFFFFD500))
            Text("Погода в районі Hellisheiði, Ісландія")
            Text("Метеорологічні дані, не показники обладнання")
            Button(onClick = vm::refresh, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                Text("Отримати реальні погодні дані")
            }
            if (state.loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = Color(0xFFFF7777)) }
            state.data?.let { data ->
                Text(if (state.error != null || state.loading) "Попередні отримані дані" else "HTTP 200 • зовнішній API", color = Color(0xFFA3E635))
                Text("Температура повітря: ${data.temperature_2m} °C")
                Text("Атмосферний тиск: ${data.surface_pressure} гПа")
                Text("Швидкість вітру: ${data.wind_speed_10m} км/год")
                Text("Час погодних даних: ${data.time} UTC")
            }
        }
    }
}
