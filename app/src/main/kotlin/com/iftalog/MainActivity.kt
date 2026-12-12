package com.iftalog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iftalog.ui.IftaAppRoot
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.theme.IftaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as IftaApp).repository
        setContent {
            val viewModel: LogbookViewModel = viewModel(factory = LogbookViewModel.factory(repository))
            IftaTheme {
                IftaAppRoot(viewModel)
            }
        }
    }
}
