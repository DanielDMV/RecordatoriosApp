package cl.actividad.recordatorios.data.remote

data class RecordatorioDto(
    val id: String,
    val titulo: String,
    val descripcion: String?,
    val categoria: String,
    val prioridad: String,
    val estado: String,
    val categoriaId: Int? = null,
    val fechaAviso: String? = null,
    val ubicacion: String? = null,
    val fechaCreacion: Long? = null
)

data class CrearRecordatorioRequest(
    val titulo: String,
    val descripcion: String?,
    val categoria: String,
    val prioridad: String,
    val estado: String,
    val categoriaId: Int? = null,
    val fechaAviso: String? = null,
    val ubicacion: String? = null,
    val fechaCreacion: Long? = null
)
