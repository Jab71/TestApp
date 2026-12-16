package com.example.testapp

import android.app.Activity
import android.os.Bundle

/**
 * Clean canvas template: pure framework activity
 * (android.app.Activity, NOT ComponentActivity) with an empty,
 * system-themed screen. Add future content inside the root layout.
 * The ActionBar title comes from the manifest label ("Test").
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.rootLayout))
    }
}
