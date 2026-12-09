package com.moniptv.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Écran où l'on saisit les identifiants Xtream Codes ou le lien M3U. */
class LoginActivity : AppCompatActivity() {

    private lateinit var rbXtream: RadioButton
    private lateinit var server: EditText
    private lateinit var username: EditText
    private lateinit var password: EditText
    private lateinit var m3uUrl: EditText
    private lateinit var btnConnect: Button
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Compte déjà enregistré : on va directement au catalogue
        AccountStore.load(this)?.let {
            Repo.account = it
            openMain()
            return
        }

        setContentView(R.layout.activity_login)
        installLivingBackground()
        listOf(R.id.wordMon, R.id.wordIptv).forEach { findViewById<TextView>(it).textSize = 34f }
        rbXtream = findViewById(R.id.rbXtream)
        server = findViewById(R.id.server)
        username = findViewById(R.id.username)
        password = findViewById(R.id.password)
        m3uUrl = findViewById(R.id.m3uUrl)
        btnConnect = findViewById(R.id.btnConnect)
        progress = findViewById(R.id.progress)
        status = findViewById(R.id.status)

        val xtreamGroup = findViewById<View>(R.id.xtreamGroup)
        val m3uGroup = findViewById<View>(R.id.m3uGroup)
        findViewById<RadioGroup>(R.id.typeGroup).setOnCheckedChangeListener { _, id ->
            val xtream = id == R.id.rbXtream
            xtreamGroup.visibility = if (xtream) View.VISIBLE else View.GONE
            m3uGroup.visibility = if (xtream) View.GONE else View.VISIBLE
            status.text = ""
        }

        btnConnect.setOnClickListener { connect() }
    }

    private fun connect() {
        var acc = if (rbXtream.isChecked) {
            Account(
                type = Account.TYPE_XTREAM,
                server = server.text.toString().trim(),
                user = username.text.toString().trim(),
                pass = password.text.toString().trim(),
            )
        } else {
            Account(type = Account.TYPE_M3U, m3uUrl = m3uUrl.text.toString().trim())
        }

        if (acc.isXtream && (acc.server.isEmpty() || acc.user.isEmpty() || acc.pass.isEmpty())) {
            status.text = "Remplissez l'adresse du serveur, le nom d'utilisateur et le mot de passe."
            return
        }
        if (!acc.isXtream && acc.m3uUrl.isEmpty()) {
            status.text = "Collez le lien de votre playlist M3U."
            return
        }

        status.text = ""
        progress.visibility = View.VISIBLE
        btnConnect.isEnabled = false

        lifecycleScope.launch {
            try {
                Repo.clear()
                Favorites.clear(this@LoginActivity)
                var message: String? = null
                // lien M3U « get.php?username=…&password=… » : on essaie d'abord en Xtream (guide TV + replay)
                acc.xtreamFromM3u()?.let { x ->
                    try {
                        message = XtreamApi(x).login()
                        acc = x
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // l'API Xtream ne répond pas : on garde la playlist M3U
                    }
                }
                if (message != null) {
                    // déjà connecté en Xtream
                } else if (acc.isXtream) {
                    message = XtreamApi(acc).login()
                } else {
                    val text = Net.get(Net.normalizeUrl(acc.m3uUrl, trimSlash = false))
                    val all = withContext(Dispatchers.Default) { M3uParser.parse(text) }
                    if (all.isEmpty()) throw IOException("aucune chaîne trouvée dans cette playlist")
                    Repo.setM3u(all)
                    message = "Playlist chargée : ${all.size} éléments"
                }
                Repo.account = acc
                AccountStore.save(this@LoginActivity, acc)
                Toast.makeText(applicationContext, message ?: "", Toast.LENGTH_LONG).show()
                openMain()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Connexion impossible : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                progress.visibility = View.GONE
                btnConnect.isEnabled = true
            }
        }
    }

    private fun openMain() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
