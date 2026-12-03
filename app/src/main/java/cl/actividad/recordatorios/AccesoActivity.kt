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
import cl.actividad.recordatorios.data.remote.ServiciosFirebase
import cl.actividad.recordatorios.data.remote.ResultadoAcceso
import cl.actividad.recordatorios.ui.theme.RecordatoriosAppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AccesoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val firebase = ServiciosFirebase.obtener(this)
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
            initializer {
                AccesoViewModel(firebase, intent.getBooleanExtra(EXTRA_SESION_INVALIDA, false))
            }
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

    companion object {
        internal const val EXTRA_SESION_INVALIDA = "cl.actividad.recordatorios.SESION_INVALIDA"
    }
}

private data class EstadoAcceso(val enCurso: Boolean = false, val error: String? = null)

private class AccesoViewModel(
    private val firebase: ServiciosFirebase,
    sesionInvalidada: Boolean
) : ViewModel() {
    val estado = MutableStateFlow(
        EstadoAcceso(error = "La sesión dejó de ser válida. Vuelve a iniciar sesión.".takeIf { sesionInvalidada })
    )

    fun mostrarSesionExistente() {
        estado.value = EstadoAcceso(enCurso = true)
    }

    fun acceder(correo: String, clave: String, registrar: Boolean) {
        if (estado.value.enCurso) return
        estado.value = EstadoAcceso(enCurso = true)
        viewModelScope.launch {
            val error = when (firebase.acceder(correo.trim(), clave, registrar)) {
                ResultadoAcceso.CORRECTO -> return@launch
                ResultadoAcceso.SIN_CONEXION -> "Sin conexión con el servicio de acceso. Inténtalo de nuevo."
                ResultadoAcceso.DATOS_INVALIDOS -> "No se pudo acceder. Revisa el correo y la contraseña."
                ResultadoAcceso.CUENTA_EXISTENTE -> "No se pudo crear la cuenta. Si ya tienes una, inicia sesión."
                ResultadoAcceso.CLAVE_DEBIL -> "Usa una contraseña de al menos seis caracteres."
                ResultadoAcceso.NO_DISPONIBLE -> "El servicio de acceso no está disponible. Inténtalo de nuevo."
            }
            estado.value = EstadoAcceso(error = error)
        }
    }
}

@Composable
private fun PantallaAcceso(
    estado: EstadoAcceso,
    acceder: (String, String, Boolean) -> Unit
) {
    var correo by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    Scaffold { espacio ->
        Column(
            modifier = Modifier.fillMaxSize().padding(espacio).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Recordatorios", style = MaterialTheme.typography.headlineMedium)
            if (BuildConfig.DEBUG) Text("Entorno local de pruebas")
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
            ) { Text(if (BuildConfig.DEBUG) "Crear cuenta de prueba" else "Crear cuenta") }
            if (estado.enCurso) {
                CircularProgressIndicator()
                Text("Comprobando el acceso…")
            }
            estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
