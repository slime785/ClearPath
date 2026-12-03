package com.clearpath.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.clearpath.app.ui.theme.SPTheme
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SPTheme {
                val auth = FirebaseAuth.getInstance()
                //Saved login from last session
                var loggedIn by remember { mutableStateOf(false) }

                if (loggedIn) {
                    ChatScreen(onLogout = {
                        auth.signOut()
                        loggedIn = false
                    })
                } else {
                    LoginScreen(onLoggedIn = { loggedIn = true })
                }
            }
        }
    }
}

@Composable
fun ChatPlaceholder(onLogout: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("You're logged in.")
        Spacer(Modifier.height(16.dp))
        Button(onClick = onLogout) { Text("Log out") }
    }
}
