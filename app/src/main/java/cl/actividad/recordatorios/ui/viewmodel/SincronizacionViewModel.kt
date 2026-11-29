package cl.actividad.recordatorios.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.actividad.recordatorios.data.sync.SincronizadorCreaciones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import cl.actividad.recordatorios.data.sync.ResultadoImportacion

class SincronizacionViewModel(
    private val sincronizador: SincronizadorCreaciones?
) : ViewModel() {

    private val _mensaje = MutableStateFlow(
        if (sincronizador == null) {
            "Servicio remoto no configurado."
        } else {
            "Sincronizacion disponible."
        }
    )

    val mensaje = _mensaje.asStateFlow()

    private val _procesando = MutableStateFlow(false)
    val procesando = _procesando.asStateFlow()

    private var reconexionPendiente = false

    fun sincronizar() = solicitarSincronizacion(automatica = false)

    fun alRecuperarConexion() = solicitarSincronizacion(automatica = true)

    private fun solicitarSincronizacion(automatica: Boolean) {
        if (_procesando.value) {
            if (automatica) reconexionPendiente = true
            return
        }
        val servicio = sincronizador ?: run {
            _mensaje.value = "No existe un servidor remoto configurado."
            return
        }

        _procesando.value = true
        viewModelScope.launch {
            try {
                if (!automatica || servicio.tieneEnviosPendientes()) {
                    ejecutarSincronizacion(servicio)
                }
                while (reconexionPendiente) {
                    reconexionPendiente = false
                    if (servicio.tieneEnviosPendientes()) {
                        ejecutarSincronizacion(servicio)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mensaje.value = "No se pudo consultar la cola local para sincronizar."
            } finally {
                _procesando.value = false
            }
        }
    }

    private suspend fun ejecutarSincronizacion(servicio: SincronizadorCreaciones) {
        _mensaje.value = "Sincronizando recordatorios..."
        try {
            val envios = servicio.enviarPendientes()
            val importacion = servicio.importarDesdeServidor()
            val resumen = "Creaciones confirmadas: ${envios.creaciones}. " +
                "Ediciones confirmadas: ${envios.ediciones}."
            val errorEnvio = envios.error?.let { " Envío pendiente: $it." }.orEmpty()
            _mensaje.value = when (importacion) {
                is ResultadoImportacion.Correcto ->
                    "$resumen$errorEnvio Importados: ${importacion.incorporados}. " +
                        "Actualizados: ${importacion.actualizados}. " +
                        "Ignorados: ${importacion.ignorados}."
                is ResultadoImportacion.Error ->
                    "$resumen$errorEnvio Consulta remota: ${importacion.mensaje}. " +
                        "Los datos locales se conservaron."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _mensaje.value = "No se pudo completar la sincronización. " +
                "Los datos locales permanecen guardados."
        }
    }
}

class SincronizacionViewModelFactory(
    private val sincronizador: SincronizadorCreaciones?
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {
        require(
            modelClass.isAssignableFrom(
                SincronizacionViewModel::class.java
            )
        )

        return SincronizacionViewModel(sincronizador) as T
    }
}
