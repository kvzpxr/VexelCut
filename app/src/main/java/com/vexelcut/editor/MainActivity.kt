package com.vexelcut.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.vexelcut.editor.ui.screens.EditorScreen
import com.vexelcut.editor.ui.screens.ProjectsHomeScreen
import com.vexelcut.editor.ui.theme.VexelCutTheme
import com.vexelcut.editor.viewmodel.EditorViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VexelCutTheme {
                val navController = rememberNavController()
                val editorViewModel = viewModel(modelClass = EditorViewModel::class.java)

                NavHost(navController = navController, startDestination = "home") {
                    composable("home") {
                        ProjectsHomeScreen(
                            viewModel = editorViewModel,
                            onProjectReady = {
                                navController.navigate("editor")
                            },
                            onOpenProject = { id ->
                                editorViewModel.openProject(id)
                                navController.navigate("editor")
                            }
                        )
                    }
                    composable("editor") {
                        EditorScreen(
                            viewModel = editorViewModel,
                            onBack = {
                                editorViewModel.setPlaying(false)
                                editorViewModel.refreshProjects()
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
        }
    }
}
