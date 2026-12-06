package com.stadnik.energymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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

// Навчальний API: відповіді формуються локально, без реального сервера.
data class DemoLogin(val email: String, val password: String)
data class DemoToken(val token: String)
data class StationDto(val temperature: Double, val pressure: Double, val power: Double)
interface StationApi {
    @POST("login") suspend fun login(@Body body: DemoLogin): DemoToken
    @GET("station") suspend fun station(@Header("Authorization") authorization: String,
                                        @Query("scenario") scenario: String): StationDto
}
private class DemoApiInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val scenario = request.url.queryParameter("scenario")
        if (scenario == "offline") throw IOException("Simulated offline")
        if (scenario == "timeout") throw SocketTimeoutException("Simulated timeout")
        val gson = Gson()
        val (code, json) = when {
            request.url.encodedPath == "/login" && request.method == "POST" -> {
                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)
                val login = gson.fromJson(buffer.readUtf8(), DemoLogin::class.java)
                if (login.email == "demo@energy.ua" && login.password == "Energy123")
                    200 to gson.toJson(DemoToken("energy-demo-token"))
                else 401 to "{\"error\":\"Unauthorized\"}"
            }
            request.header("Authorization") != "Bearer energy-demo-token" || scenario == "401" ->
                401 to "{\"error\":\"Unauthorized\"}"
            scenario == "500" -> 500 to "{\"error\":\"Server error\"}"
            request.url.encodedPath == "/station" -> 200 to gson.toJson(StationDto(168.4, 12.8, 25.6))
            else -> 404 to "{\"error\":\"Not found\"}"
        }
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(code).message(if (code == 200) "OK" else "Demo error")
            .body(json.toResponseBody("application/json".toMediaType())).build()
    }
}
class RemoteStationDataSource(private val api: StationApi) {
    suspend fun login(email: String, password: String) = api.login(DemoLogin(email, password))
    suspend fun fetch(token: String, scenario: String) = api.station("Bearer $token", scenario)
}
class StationNetworkRepository(private val remote: RemoteStationDataSource) {
    private var token: String? = null
    private var cached: StationDto? = null
    suspend fun authenticate(email: String, password: String) { token = remote.login(email, password).token }
    suspend fun fetch(scenario: String): StationDto = remote.fetch(token.orEmpty(), scenario).also { cached = it }
    fun cachedData() = cached
    fun logout() { token = null; cached = null }
}
data class NetworkUiState(val authorized: Boolean = false, val loading: Boolean = false,
                          val data: StationDto? = null, val message: String = "Отримайте тестовий токен", val error: Boolean = false)
class StationNetworkViewModel : ViewModel() {
    private val api = Retrofit.Builder().baseUrl("https://energy.example/")
        .client(OkHttpClient.Builder().addInterceptor(DemoApiInterceptor()).build())
        .addConverterFactory(GsonConverterFactory.create()).build().create(StationApi::class.java)
    private val repository = StationNetworkRepository(RemoteStationDataSource(api))
    private val _state = MutableStateFlow(NetworkUiState())
    val state = _state.asStateFlow()
    private var lastScenario = "ok"
    private fun execute(action: suspend () -> Unit) {
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, error = false, message = "Виконується запит…")
        viewModelScope.launch {
            try { kotlinx.coroutines.delay(500); action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val unauthorized = e is HttpException && e.code() == 401
                val message = when (e) {
                    is HttpException -> when (e.code()) { 401 -> "HTTP 401: потрібна авторизація"; 500 -> "HTTP 500: помилка сервера"; else -> "HTTP ${e.code()}" }
                    is SocketTimeoutException -> "Перевищено час очікування"
                    is IOException -> "Немає мережевого з’єднання (симуляція)"
                    else -> "Не вдалося обробити відповідь"
                }
                val cached = if (unauthorized) null else repository.cachedData()
                if (unauthorized) repository.logout()
                _state.value = _state.value.copy(authorized = _state.value.authorized && !unauthorized,
                    data = cached, error = true, message = message + if (cached != null) " • показано кеш" else "")
            } finally { _state.value = _state.value.copy(loading = false) }
        }
    }
    fun login() = execute { repository.authenticate("demo@energy.ua", "Energy123"); _state.value = _state.value.copy(authorized = true, message = "Тестовий Bearer-токен отримано") }
    fun fetch(scenario: String = "ok") { if (_state.value.loading) return; lastScenario = scenario; execute {
        val data = repository.fetch(scenario); _state.value = _state.value.copy(data = data, message = "HTTP 200 • JSON успішно оброблено")
    } }
    fun retry() = fetch(lastScenario)
    fun logout() { if (!_state.value.loading) { repository.logout(); _state.value = NetworkUiState() } }
}
@Composable
fun NetworkScreen(vm: StationNetworkViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    Text("REST API • Retrofit / Gson", color = Color(0xFFFFD500))
    Text("Локальна симуляція HTTP. Не підключено до реальної станції.")
    Text(if (state.authorized) "Авторизація: активна" else "Авторизація: відсутня")
    Button(onClick = { vm.login() }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Отримати тестовий токен") }
    OutlinedButton(onClick = { vm.logout() }, enabled = !state.loading && state.authorized, modifier = Modifier.fillMaxWidth()) { Text("Скинути токен") }
    Button(onClick = { vm.fetch() }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Отримати показники API") }
    if (state.loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    Text(state.message, color = if (state.error) Color(0xFFFF7777) else Color(0xFFA3E635))
    state.data?.let { data -> Card(modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Температура: ${data.temperature} °C"); Text("Тиск: ${data.pressure} бар"); Text("Потужність: ${data.power} МВт")
    } } }
    Text("Тестування помилок")
    listOf("401" to "HTTP 401", "500" to "HTTP 500", "offline" to "Немає мережі", "timeout" to "Тайм-аут").forEach { (scenario, label) ->
        OutlinedButton(onClick = { vm.fetch(scenario) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
    if (state.error) OutlinedButton(onClick = { vm.retry() }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Повторити запит") }
}
