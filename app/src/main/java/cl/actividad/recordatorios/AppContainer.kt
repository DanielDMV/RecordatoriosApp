package cl.actividad.recordatorios

import android.content.Context
import androidx.room.ExperimentalRoomApi
import androidx.room.Room
import cl.actividad.recordatorios.data.RepositorioRecordatoriosSincronizados
import cl.actividad.recordatorios.data.local.RecordatoriosDatabase
import cl.actividad.recordatorios.data.local.RoomRecordatoriosRepository
import cl.actividad.recordatorios.data.local.migration.MIGRATION_1_2
import cl.actividad.recordatorios.data.local.migration.MIGRATION_2_3
import cl.actividad.recordatorios.data.local.migration.MIGRATION_3_4
import cl.actividad.recordatorios.data.preferences.DataStorePreferencesRepository
import cl.actividad.recordatorios.data.preferences.UserPreferencesRepository
import cl.actividad.recordatorios.data.remote.FirebaseEmuladores
import cl.actividad.recordatorios.data.sync.SincronizadorCreaciones
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object AppContainer {
    private val repositoriosPorCuenta = mutableMapOf<String, RepositorioRecordatoriosSincronizados>()
    private var preferencias: UserPreferencesRepository? = null

    @Synchronized
    fun preferencias(context: Context): UserPreferencesRepository =
        preferencias ?: DataStorePreferencesRepository(context.applicationContext).also {
            preferencias = it
        }

    @OptIn(ExperimentalRoomApi::class)
    @Synchronized
    fun recordatorios(
        context: Context,
        firebase: FirebaseEmuladores,
        uid: String
    ): RepositorioRecordatoriosSincronizados {
        require(firebase.uid == uid)
        return repositoriosPorCuenta.getOrPut(uid) {
            val database = Room.databaseBuilder(
                context.applicationContext,
                RecordatoriosDatabase::class.java,
                nombreBasePorCuenta(uid)
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .setAutoCloseTimeout(30, TimeUnit.SECONDS)
                .build()
            RepositorioRecordatoriosSincronizados(
                RoomRecordatoriosRepository(database),
                SincronizadorCreaciones(database, firebase.fuenteRecordatorios(uid))
            )
        }
    }

    internal fun nombreBasePorCuenta(uid: String): String {
        val claveLocal = MessageDigest.getInstance("SHA-256")
            .digest(uid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "recordatorios-$claveLocal.db"
    }
}
