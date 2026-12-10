package app.dipash.pipstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.dipash.pipstudio.ui.CharactersScreen
import app.dipash.pipstudio.ui.HomeScreen
import app.dipash.pipstudio.ui.Navy
import app.dipash.pipstudio.ui.PipTheme
import app.dipash.pipstudio.ui.ProjectScreen
import app.dipash.pipstudio.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val studio = (application as PipApp).studio
        setContent {
            PipTheme {
                val nav = rememberNavController()
                Box(Modifier.fillMaxSize().background(Navy).navigationBarsPadding()) {
                    NavHost(nav, startDestination = "home") {
                        composable("home") {
                            HomeScreen(studio, open = { nav.navigate("project/$it") }, characters = { nav.navigate("characters") },
                                settings = { nav.navigate("settings") })
                        }
                        composable("project/{id}") { e ->
                            ProjectScreen(studio, e.arguments?.getString("id") ?: "", back = { nav.popBackStack() })
                        }
                        composable("characters") { CharactersScreen(studio, back = { nav.popBackStack() }) }
                        composable("settings") { SettingsScreen(studio, back = { nav.popBackStack() }) }
                    }
                }
            }
        }
    }
}
