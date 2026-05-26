package com.example.ex3

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.logging.DEFAULT
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Context.authDataStore by preferencesDataStore(name = "auth_storage")

class MainActivity : AppCompatActivity() {
    private val client = HttpClient(Android) {
        install(Logging) {
            logger = Logger.DEFAULT
            level = LogLevel.INFO
        }
    }
    private val storage by lazy { AuthStorage(this) }
    private val repository by lazy { UsersRepository(client, storage) }
    private var users: List<AppUser> = emptyList()
    private var currentUserId: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val token = storage.tokenFlow.first()
            currentUserId = storage.userIdFlow.first()
            if (token.isNullOrBlank()) renderLogin() else loadUsers()
        }
    }

    private fun renderLogin() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        val username = EditText(this).apply {
            hint = "username"
            setText("emilys")
        }
        val password = EditText(this).apply {
            hint = "password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText("emilyspass")
        }
        val loginButton = Button(this).apply { text = "Войти" }
        val status = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
        }
        loginButton.setOnClickListener {
            status.text = ""
            loginButton.isEnabled = false
            root.addView(ProgressBar(this), LinearLayout.LayoutParams(-2, -2))
            lifecycleScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        repository.login(username.text.toString(), password.text.toString())
                    }
                }.onSuccess {
                    currentUserId = it
                    loadUsers()
                }.onFailure {
                    loginButton.isEnabled = true
                    status.text = "Ошибка: ${it.message ?: "Неверные данные или нет соединения"}"
                    root.removeViewAt(root.childCount - 1)
                }
            }
        }
        root.addView(TextView(this).apply {
            text = "Авторизация"
            textSize = 26f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(username, LinearLayout.LayoutParams(-1, -2))
        root.addView(password, LinearLayout.LayoutParams(-1, -2))
        root.addView(loginButton, LinearLayout.LayoutParams(-1, -2))
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun loadUsers() {
        renderLoading()
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.loadUsers() } }
                .onSuccess {
                    users = it
                    renderUsers()
                }
                .onFailure { renderError(it.message ?: "Не удалось загрузить пользователей") { loadUsers() } }
        }
    }

    private fun loadUserDetail(id: Int) {
        renderLoading()
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.loadUser(id) } }
                .onSuccess { renderDetail(it) }
                .onFailure { renderError(it.message ?: "Не удалось загрузить пользователя") { loadUserDetail(id) } }
        }
    }

    private fun renderLoading() {
        setContentView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(ProgressBar(this@MainActivity))
        })
    }

    private fun renderError(message: String, retry: () -> Unit) {
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            addView(TextView(this@MainActivity).apply {
                text = "Ошибка: $message"
                textSize = 18f
                gravity = Gravity.CENTER
            })
            addView(Button(this@MainActivity).apply {
                text = "Повторить"
                setOnClickListener { retry() }
            })
        })
    }

    private fun renderUsers() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        root.addView(TextView(this).apply {
            text = "Пользователи"
            textSize = 24f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = UserAdapter(users) { loadUserDetail(it.id) }
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun renderDetail(user: AppUser) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        root.addView(Button(this).apply {
            text = "Назад"
            setOnClickListener { renderUsers() }
        })
        root.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            Glide.with(this@MainActivity).load(user.image).into(this)
        }, LinearLayout.LayoutParams(-1, 420))
        root.addView(TextView(this).apply {
            text = "${user.firstName} ${user.lastName}\n@${user.username}\n${user.email}"
            textSize = 20f
            setPadding(0, 18, 0, 18)
        })
        if (user.id == currentUserId) {
            root.addView(Button(this).apply {
                text = "Выйти"
                setOnClickListener {
                    lifecycleScope.launch {
                        storage.clearSession()
                        currentUserId = null
                        Toast.makeText(this@MainActivity, "Вы вышли из аккаунта", Toast.LENGTH_SHORT).show()
                        renderLogin()
                    }
                }
            })
        }
        setContentView(root)
    }
}

class AuthStorage(private val context: Context) {
    private val tokenKey = stringPreferencesKey("token")
    private val userIdKey = stringPreferencesKey("user_id")
    val tokenFlow: Flow<String?> = context.authDataStore.data.map { it[tokenKey] }
    val userIdFlow: Flow<Int?> = context.authDataStore.data.map { it[userIdKey]?.toIntOrNull() }

    suspend fun saveSession(token: String, userId: Int) {
        context.authDataStore.edit {
            it[tokenKey] = token
            it[userIdKey] = userId.toString()
        }
    }

    suspend fun clearSession() {
        context.authDataStore.edit {
            it.remove(tokenKey)
            it.remove(userIdKey)
        }
    }
}

class UsersRepository(
    private val client: HttpClient,
    private val storage: AuthStorage
) {
    suspend fun login(username: String, password: String): Int {
        val body = JSONObject().put("username", username).put("password", password)
        val response = client.post("https://dummyjson.com/auth/login") {
            header("Content-Type", "application/json")
            setBody(body.toString())
        }.bodyAsText()
        val json = JSONObject(response)
        val token = json.optString("token").ifBlank { json.optString("accessToken") }
        if (token.isBlank()) error(json.optString("message", "Неверные данные"))
        val userId = json.optInt("id", 1)
        storage.saveSession(token, userId)
        return userId
    }

    suspend fun loadUsers(): List<AppUser> {
        val token = storage.tokenFlow.first().orEmpty()
        val response = client.get("https://dummyjson.com/users") { bearerAuth(token) }.bodyAsText()
        val array = JSONObject(response).getJSONArray("users")
        return List(array.length()) { index -> array.getJSONObject(index).toAppUser() }
    }

    suspend fun loadUser(id: Int): AppUser {
        val token = storage.tokenFlow.first().orEmpty()
        val response = client.get("https://dummyjson.com/users/$id") { bearerAuth(token) }.bodyAsText()
        return JSONObject(response).toAppUser()
    }
}

data class AppUser(
    val id: Int,
    val firstName: String,
    val lastName: String,
    val username: String,
    val email: String,
    val image: String
)

private fun JSONObject.toAppUser() = AppUser(
    id = getInt("id"),
    firstName = optString("firstName"),
    lastName = optString("lastName"),
    username = optString("username"),
    email = optString("email"),
    image = optString("image")
)

class UserAdapter(
    private val items: List<AppUser>,
    private val onClick: (AppUser) -> Unit
) : RecyclerView.Adapter<UserAdapter.Holder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val row = LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(12, 12, 12, 12)
            background = parent.context.getDrawable(android.R.drawable.dialog_holo_light_frame)
        }
        row.addView(ImageView(parent.context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, LinearLayout.LayoutParams(140, 140))
        row.addView(TextView(parent.context).apply {
            textSize = 16f
            setPadding(12, 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return Holder(row)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val user = items[position]
        val row = holder.itemView as LinearLayout
        val image = row.getChildAt(0) as ImageView
        val text = row.getChildAt(1) as TextView
        Glide.with(image).load(user.image).into(image)
        text.text = "${user.firstName} ${user.lastName}\n@${user.username}\n${user.email}"
        row.setOnClickListener { onClick(user) }
    }

    override fun getItemCount() = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view)
}
