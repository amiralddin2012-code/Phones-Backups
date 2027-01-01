package com.example.backupsync
import android.content.Intent
import android.widget.Button
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
class SplashActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val launchMain = Runnable { startActivity(Intent(this, MainActivity::class.java)); finish() }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContentView(R.layout.activity_splash)
        findViewById<Button>(R.id.splashDonateButton).setOnClickListener {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.buymeacoffee.com/"))) }
        }
        handler.postDelayed(launchMain, 5_000L) }
    override fun onDestroy() { handler.removeCallbacks(launchMain); super.onDestroy() }
}