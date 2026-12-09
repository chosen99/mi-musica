package mx.atoledo.musica.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import mx.atoledo.musica.AppViewModel

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Inicio", Icons.Rounded.Home),
    Tab("artists", "Artistas", Icons.Rounded.LibraryMusic),
    Tab("search", "Buscar", Icons.Rounded.Search),
)

@Composable
fun App(vm: AppViewModel) {
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    if (loggedIn) {
        StartupPermissions()
        MainShell(vm)
    } else {
        LoginScreen(vm)
    }
}

@Composable
private fun StartupPermissions() {
    if (Build.VERSION.SDK_INT < 31) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        // "Dispositivos cercanos" sirve para pausar cuando el telefono Bluetooth esta en llamada
        launcher.launch(
            listOfNotNull(
                Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 },
                Manifest.permission.BLUETOOTH_CONNECT,
            ).toTypedArray()
        )
    }
}

@Composable
private fun MainShell(vm: AppViewModel) {
    val nav = rememberNavController()
    val ps by vm.player.state.collectAsStateWithLifecycle()
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val backStack by nav.currentBackStackEntryAsState()
    val openAlbum: (String) -> Unit = { nav.navigate("album/${Uri.encode(it)}") }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Column {
                    if (ps.hasMedia) MiniPlayer(ps, { showPlayer = true }, vm.player::toggle, vm.player::next)
                    NavigationBar {
                        tabs.forEach { t ->
                            NavigationBarItem(
                                selected = backStack?.destination?.hierarchy?.any { it.route == t.route } == true,
                                onClick = {
                                    nav.navigate(t.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(t.icon, null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { pad ->
            NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
                composable("home") {
                    HomeScreen(vm, onAlbum = { openAlbum(it.key) }, onSettings = { nav.navigate("settings") })
                }
                composable("settings") { SettingsScreen(vm) { nav.popBackStack() } }
                composable("artists") { ArtistsScreen(vm) { nav.navigate("artist/${Uri.encode(it)}") } }
                composable("search") { SearchScreen(vm) { openAlbum(it.key) } }
                composable("album/{key}") { e ->
                    AlbumScreen(vm, e.arguments?.getString("key").orEmpty()) { nav.popBackStack() }
                }
                composable("artist/{folder}") { e ->
                    ArtistScreen(
                        vm, e.arguments?.getString("folder").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onAlbum = { openAlbum(it.key) },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = showPlayer && ps.hasMedia,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(vm, ps) { showPlayer = false }
        }
    }
}

@Composable
private fun LoginScreen(vm: AppViewModel) {
    val ui by vm.loginUi.collectAsStateWithLifecycle()
    var server by rememberSaveable { mutableStateOf(vm.store.lastServer() ?: "") }
    var user by rememberSaveable { mutableStateOf(vm.store.lastUser() ?: "") }
    var pass by rememberSaveable { mutableStateOf("") }
    var showPass by rememberSaveable { mutableStateOf(false) }
    val canLogin = !ui.loading && server.isNotBlank() && user.isNotBlank() && pass.isNotEmpty()

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppLogo(Modifier.size(72.dp))
            Text("Mi Música", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text("Conéctate a tu servidor Navidrome", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = server, onValueChange = { server = it }, label = { Text("Servidor") }, singleLine = true,
                placeholder = { Text("https://musica.tudominio.com") },
                supportingText = { Text("Dirección de tu Navidrome; en casa también sirve http://192.168.1.10:4533") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = user, onValueChange = { user = it }, label = { Text("Usuario") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pass, onValueChange = { pass = it }, label = { Text("Contraseña") }, singleLine = true,
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Mostrar contraseña")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { vm.login(server, user, pass) },
                enabled = canLogin,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (ui.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Text("Entrar")
            }
        }
    }
}
