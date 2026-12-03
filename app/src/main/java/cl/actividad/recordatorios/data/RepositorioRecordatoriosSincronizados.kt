package cl.actividad.recordatorios.data

import cl.actividad.recordatorios.data.sync.SincronizadorCreaciones

class RepositorioRecordatoriosSincronizados(
    local: RecordatoriosRepository,
    private val sincronizador: SincronizadorCreaciones
) : RecordatoriosRepository by local {
    suspend fun tieneEnviosPendientes() = sincronizador.tieneEnviosPendientes()
    suspend fun enviarPendientes() = sincronizador.enviarPendientes()
    suspend fun importarDesdeServidor() = sincronizador.importarDesdeServidor()
}
