package com.qingyu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.qingyu.app.ui.QingyuRoot
import com.qingyu.app.ui.theme.QingyuTheme
import com.qingyu.app.ui.theme.WarmCream

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as QingyuApp
        setContent {
            QingyuTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = WarmCream) {
                    QingyuRoot(repository = app.repository)
                }
            }
        }
    }
}
