package com.example.adblockdns

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.Composable

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                StartVpnButton()
            }
        }
    }

    @Composable
    fun StartVpnButton() {
        Button(onClick = {
            val intent = VpnService.prepare(this)
            if (intent != null) {
                startActivityForResult(intent, 0)
            } else {
                startService(Intent(this, AdBlockVpnService::class.java))
            }
        }) {
            Text("Start AdBlock VPN")
        }
    }
}
