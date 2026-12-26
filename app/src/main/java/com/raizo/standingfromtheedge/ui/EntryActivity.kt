package com.raizo.standingfromtheedge.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import com.raizo.standingfromtheedge.R

/** Entry screen shown on every launch: fades into Home after about 1.5 s, or on tap. */
class EntryActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTheme(R.style.EntryTheme)
        setContentView(R.layout.activity_entry)

        val art = findViewById<EntryArtView>(R.id.entryArt)
        val text = findViewById<android.view.View>(R.id.entryText)
        art.alpha = 0f
        text.alpha = 0f
        art.animate().alpha(1f).setDuration(420L).interpolator = DecelerateInterpolator()
        text.animate().alpha(1f).setDuration(620L).setStartDelay(120L)

        // Tap anywhere to skip the splash without waiting for the timer.
        window.decorView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) goHome()
            true
        }
        handler.postDelayed({ goHome() }, 1500L)
    }

    private fun goHome() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        val content = window.decorView
        content.animate().alpha(0f).setDuration(260L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    startActivity(Intent(this@EntryActivity, MainActivity::class.java))
                    finish()
                    overridePendingTransition(0, 0)
                }
            })
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
