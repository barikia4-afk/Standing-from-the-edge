package com.raizo.standingfromtheedge.ui

import android.app.Activity
import android.os.Bundle


/** Main host screen holding the five configuration screens. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = android.widget.TextView(this).apply {
            text = "Standing from the edge"
            textSize = 24f
        }
        setContentView(view)
    }
}
