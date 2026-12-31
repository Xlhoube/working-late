package com.xlhoube.workinglate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.xlhoube.workinglate.ui.WorkingLateApp
import com.xlhoube.workinglate.ui.theme.WorkingLateTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      WorkingLateTheme {
        WorkingLateApp()
      }
    }
  }
}
