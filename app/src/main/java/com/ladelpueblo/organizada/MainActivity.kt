package com.ladelpueblo.organizada

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ladelpueblo.organizada.ui.WelcomeScreen
import com.ladelpueblo.organizada.ui.theme.OrganizadaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OrganizadaTheme {
                WelcomeScreen()
            }
        }
    }
}
