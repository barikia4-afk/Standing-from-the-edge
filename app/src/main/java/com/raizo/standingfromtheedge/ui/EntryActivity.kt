package com.raizo.standingfromtheedge.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent


/** Entry screen shown on every launch: fades into Home after about 1.5 seconds, or on tap. */
class EntryActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Placeholder minimal view for skeleton build; replaced in the look step.
        val view = android.widget.TextView(this).apply {
            text = "Raizo\nStanding from the edge"
            textSize = 28f
            setTextColor(0xFFEADBC8.toInt())
        }
        setContentView(view)
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) goHome()
            true
        }
        handler.postDelayed({ goHome() }, 1500L)
    }

    private fun goHome() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
