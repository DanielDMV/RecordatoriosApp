package cl.actividad.recordatorios

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import cl.actividad.recordatorios.data.remote.FirebaseEmuladores
import cl.actividad.recordatorios.ui.theme.RecordatoriosAppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AccesoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val firebase = FirebaseEmuladores.obtener(this)
        if (firebase == null) {
            setContent {
                RecordatoriosAppTheme {
                    Scaffold { espacio ->
                        Text(
                            "Esta compilación todavía no tiene un entorno Firebase configurado.",
                            Modifier.padding(espacio).padding(24.dp)
                        )
                    }
                }
            }
            return
        }

        val modelo = ViewModelProvider(this, viewModelFactory {
            initializer { AccesoViewModel(firebase) }
        })[AccesoViewModel::class.java]
        if (firebase.uid != null) modelo.mostrarSesionExistente()

        lifecycleScope.launch {
            firebase.sesiones.filterNotNull().first()
            startActivity(Intent(this@AccesoActivity, MainActivity::class.java))
            finish()
        }

        setContent {
            RecordatoriosAppTheme {
                val estado by modelo.estado.collectAsStateWithLifecycle()
                PantallaAcceso(estado, modelo::acceder)
            }
        }
    }
}

private data class EstadoAcceso(val enCurso: Boolean = false, val error: String? = null)

private class AccesoViewModel(private val firebase: FirebaseEmuladores) : ViewModel() {
    val estado = MutableStateFlow(EstadoAcceso())

    fun mostrarSesionExistente() {
        estado.value = EstadoAcceso(enCurso = true)
    }

    fun acceder(correo: String, clave: String, registrar: Boolean) {
        if (estado.value.enCurso) return
        estado.value = EstadoAcceso(enCurso = true)
        viewModelScope.launch {
            try {
                firebase.ingresar(correo.trim(), clave, registrar)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                estado.value = EstadoAcceso(
                    error = if (registrar) "No se pudo crear la cuenta de prueba."
                    else "No se pudo iniciar sesión. Revisa tus datos y el emulador de Firebase."
                )
            }
        }
    }
}

@Composable
private fun PantallaAcceso(
    estado: EstadoAcceso,
    acceder: (String, String, Boolean) -> Unit
) {
    var correo by rememberSaveable { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    Scaffold { espacio ->
        Column(
            modifier = Modifier.fillMaxSize().padding(espacio).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Recordatorios", style = MaterialTheme.typography.headlineMedium)
            Text("Entorno local de pruebas")
            OutlinedTextField(
                value = correo,
                onValueChange = { correo = it },
                label = { Text("Correo") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !estado.enCurso,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = clave,
                onValueChange = { clave = it },
                label = { Text("Contraseña") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !estado.enCurso,
                modifier = Modifier.fillMaxWidth()
            )
            val habilitado = !estado.enCurso && correo.isNotBlank() && clave.length >= 6
            Button(
                onClick = {
                    acceder(correo, clave, false)
                    clave = ""
                },
                enabled = habilitado
            ) { Text("Iniciar sesión") }
            OutlinedButton(
                onClick = {
                    acceder(correo, clave, true)
                    clave = ""
                },
                enabled = habilitado
            ) { Text("Crear cuenta de prueba") }
            if (estado.enCurso) CircularProgressIndicator()
            estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
