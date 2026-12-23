package fr.vincent.monpoele.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.vincent.monpoele.StoveViewModel
import fr.vincent.monpoele.UiState

@Composable
fun LoginScreen(ui: UiState, model: StoveViewModel) = Column(Modifier.padding(horizontal = 24.dp, vertical = 48.dp), Arrangement.spacedBy(16.dp)) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = email.isNotBlank() && password.isNotEmpty() && !ui.sending
    val connect = { if (ready) model.login(email, password) }
    Text("Connecte ton poêle", style = MaterialTheme.typography.headlineLarge)
    Text("Avec le compte que tu utilises dans Easy Connect. Il reste chiffré sur ce téléphone.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, label = { Text("E-mail") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), shape = RoundedCornerShape(14.dp),
    )
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.Password }, label = { Text("Mot de passe") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardActions = KeyboardActions { connect() },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), shape = RoundedCornerShape(14.dp),
    )
    WideButton("Se connecter", { connect() }, enabled = ready, busy = ui.sending)
}

@SuppressLint("BatteryLife") // appli personnelle, non publiée
@Composable
fun SettingsScreen(ui: UiState, model: StoveViewModel) = Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
    val context = LocalContext.current
    val notifications = context.getSystemService(NotificationManager::class.java)
    val power = context.getSystemService(PowerManager::class.java)
    var notified by remember { mutableStateOf(notifications.areNotificationsEnabled()) }
    var unrestricted by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    var leaving by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notified = notifications.areNotificationsEnabled()
        unrestricted = power.isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose { }
    }
    val openSettings = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notified = granted
        if (!granted) openSettings() // Android ne repose pas la question après deux refus
    }

    // Ces deux demandes disparaissent une fois l'autorisation donnée.
    if (!notified) Panel {
        Text("Alertes", style = MaterialTheme.typography.titleLarge)
        Text("Les notifications sont désactivées : tu ne seras pas prévenu en cas d'alarme.", Modifier.padding(top = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        WideButton("Être prévenu", { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings() }, Modifier.padding(top = 14.dp))
    }
    if (!unrestricted) Panel {
        Text("Fonctionnement en arrière-plan", style = MaterialTheme.typography.titleLarge)
        Text(
            "Android peut retarder les changements de température et les alertes pour économiser la batterie.",
            Modifier.padding(top = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WideButton(
            "Autoriser", { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) },
            Modifier.padding(top = 14.dp),
        )
    }
    Panel {
        Text("Compte Easy Connect", style = MaterialTheme.typography.titleLarge)
        Text(ui.email.orEmpty(), Modifier.padding(top = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ leaving = true }, Modifier.padding(top = 6.dp)) { Text("Se déconnecter", color = MaterialTheme.colorScheme.error) }
    }
    if (leaving) AlertDialog(
        { leaving = false }, { TextButton({ leaving = false; model.logout() }) { Text("Se déconnecter", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ leaving = false }) { Text("Annuler") } }, title = { Text("Se déconnecter ?") },
        text = { Text("Les noms et les températures de tes programmes seront effacés du téléphone. Le poêle garde ses horaires.") },
    )
}
