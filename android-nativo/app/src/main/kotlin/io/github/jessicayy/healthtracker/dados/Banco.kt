package io.github.jessicayy.healthtracker.dados

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import io.github.jessicayy.healthtracker.nucleo.Alerta
import io.github.jessicayy.healthtracker.nucleo.EventoConsentimento
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.Nutriente
import io.github.jessicayy.healthtracker.nucleo.RefeicaoFavorita
import io.github.jessicayy.healthtracker.nucleo.RegistroAgua
import io.github.jessicayy.healthtracker.nucleo.RegistroAlimento
import io.github.jessicayy.healthtracker.nucleo.RegistroSono
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

// As entidades só embrulham as classes do núcleo, para existir uma única definição de cada registro.

@Entity(tableName = "alimento", primaryKeys = ["id"], indices = [Index("dia")])
data class AlimentoEntidade(@Embedded val registro: RegistroAlimento)

@Entity(tableName = "agua", primaryKeys = ["id"], indices = [Index("dia")])
data class AguaEntidade(@Embedded val registro: RegistroAgua)

@Entity(tableName = "sono", primaryKeys = ["id"], indices = [Index("dia")])
data class SonoEntidade(@Embedded val registro: RegistroSono)

@Entity(tableName = "refeicao_favorita", primaryKeys = ["id"])
data class FavoritaEntidade(@Embedded val favorita: RefeicaoFavorita)

@Entity(tableName = "alerta", primaryKeys = ["id"])
data class AlertaEntidade(@Embedded val alerta: Alerta)

@Entity(tableName = "consentimento", primaryKeys = ["id"])
data class ConsentimentoEntidade(@Embedded val evento: EventoConsentimento)

/** Perfil e estado do backup, em pares de chave e valor. */
@Entity(tableName = "configuracao")
data class Configuracao(@PrimaryKey val chave: String, val valor: String)

class Conversores {
    @TypeConverter fun nutrientesParaTexto(v: Map<Nutriente, Double>): String = Json.encodeToString(v)
    @TypeConverter fun textoParaNutrientes(v: String): Map<Nutriente, Double> = Json.decodeFromString(v)
    @TypeConverter fun itensParaTexto(v: List<ItemRefeicao>): String = Json.encodeToString(v)
    @TypeConverter fun textoParaItens(v: String): List<ItemRefeicao> = Json.decodeFromString(v)
}

@Dao
interface RegistroDao {
    @Query("SELECT * FROM alimento WHERE dia >= :desde ORDER BY instante DESC")
    fun alimentosDesde(desde: String): Flow<List<AlimentoEntidade>>

    @Query("SELECT * FROM agua WHERE dia >= :desde ORDER BY instante DESC")
    fun aguasDesde(desde: String): Flow<List<AguaEntidade>>

    @Query("SELECT * FROM sono WHERE dia >= :desde ORDER BY inicio DESC")
    fun sonosDesde(desde: String): Flow<List<SonoEntidade>>

    @Query("SELECT * FROM refeicao_favorita ORDER BY nome")
    fun favoritas(): Flow<List<FavoritaEntidade>>

    @Query("SELECT * FROM alerta ORDER BY geradoEm DESC, id")
    fun alertas(): Flow<List<AlertaEntidade>>

    @Query("SELECT * FROM consentimento ORDER BY instante DESC")
    fun consentimentos(): Flow<List<ConsentimentoEntidade>>

    @Query("SELECT valor FROM configuracao WHERE chave = :chave")
    fun observarConfiguracao(chave: String): Flow<String?>

    @Query("SELECT valor FROM configuracao WHERE chave = :chave")
    suspend fun configuracao(chave: String): String?

    @Upsert suspend fun gravarAlimentos(v: List<AlimentoEntidade>)
    @Upsert suspend fun gravarAguas(v: List<AguaEntidade>)
    @Upsert suspend fun gravarSonos(v: List<SonoEntidade>)
    @Upsert suspend fun gravarFavoritas(v: List<FavoritaEntidade>)
    @Upsert suspend fun gravarAlertas(v: List<AlertaEntidade>)
    @Upsert suspend fun gravarConsentimentos(v: List<ConsentimentoEntidade>)
    @Upsert suspend fun gravarConfiguracao(v: Configuracao)

    @Query("DELETE FROM alimento WHERE id IN (:ids)") suspend fun apagarAlimentos(ids: List<String>)
    @Query("DELETE FROM agua WHERE id IN (:ids)") suspend fun apagarAguas(ids: List<String>)
    @Query("DELETE FROM sono WHERE id IN (:ids)") suspend fun apagarSonos(ids: List<String>)
    @Query("DELETE FROM refeicao_favorita WHERE id = :id") suspend fun apagarFavorita(id: String)
    @Query("DELETE FROM configuracao WHERE chave = :chave") suspend fun apagarConfiguracao(chave: String)
}

@Database(
    entities = [
        AlimentoEntidade::class, AguaEntidade::class, SonoEntidade::class, FavoritaEntidade::class,
        AlertaEntidade::class, ConsentimentoEntidade::class, Configuracao::class,
    ],
    version = 1,
)
@TypeConverters(Conversores::class)
abstract class Banco : RoomDatabase() {
    abstract fun registros(): RegistroDao

    companion object {
        const val NOME = "healthtracker.db"

        fun abrir(contexto: Context, chave: ByteArray, nome: String = NOME): Banco {
            System.loadLibrary("sqlcipher")
            // Formato x'...' do SQLCipher: usa os 32 bytes direto como chave, sem derivar senha.
            val crua = "x'" + chave.joinToString("") { "%02x".format(it) } + "'"
            return Room.databaseBuilder(contexto, Banco::class.java, nome)
                .openHelperFactory(SupportOpenHelperFactory(crua.toByteArray()))
                .build()
        }
    }
}
