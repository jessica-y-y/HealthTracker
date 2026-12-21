package io.github.jessicayy.healthtracker.saude

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import io.github.jessicayy.healthtracker.nucleo.HashRegistro
import io.github.jessicayy.healthtracker.nucleo.Nutriente
import io.github.jessicayy.healthtracker.nucleo.Origem
import io.github.jessicayy.healthtracker.nucleo.RegistroAgua
import io.github.jessicayy.healthtracker.nucleo.RegistroAlimento
import io.github.jessicayy.healthtracker.nucleo.RegistroSono
import io.github.jessicayy.healthtracker.nucleo.TipoRefeicao
import io.github.jessicayy.healthtracker.nucleo.comHash
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** Leitura do Health Connect. Lista nula significa que a pessoa não autorizou aquela categoria. */
class LeituraSaude(
    val desde: LocalDate,
    val alimentos: List<RegistroAlimento>?,
    val aguas: List<RegistroAgua>?,
    val sonos: List<RegistroSono>?,
)

/** Só lê. O app nunca escreve no Health Connect. */
class LeitorHealthConnect(private val contexto: Context) {
    enum class Situacao { DISPONIVEL, PRECISA_INSTALAR, INDISPONIVEL }

    fun situacao(): Situacao = when (HealthConnectClient.getSdkStatus(contexto)) {
        HealthConnectClient.SDK_AVAILABLE -> Situacao.DISPONIVEL
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Situacao.PRECISA_INSTALAR
        else -> Situacao.INDISPONIVEL
    }

    suspend fun permissoesConcedidas(): Set<String> =
        cliente().permissionController.getGrantedPermissions().intersect(PERMISSOES)

    suspend fun revogar() = cliente().permissionController.revokeAllPermissions()

    /** Sem a permissão extra de histórico, o Health Connect só entrega os últimos 30 dias. */
    suspend fun ler(fuso: ZoneId = ZoneId.systemDefault()): LeituraSaude {
        val concedidas = permissoesConcedidas()
        // Um dia de folga: na borda dos 30 dias o primeiro dia viria incompleto
        val desde = LocalDate.now(fuso).minusDays(DIAS - 1)
        val filtro = TimeRangeFilter.after(desde.atStartOfDay(fuso).toInstant())

        fun dia(instante: Instant, deslocamento: ZoneOffset?) =
            instante.atZone(deslocamento ?: fuso).toLocalDate()

        suspend fun <T : Record> lerSePermitido(tipo: KClass<T>): List<T>? =
            if (HealthPermission.getReadPermission(tipo) in concedidas) lerTudo(tipo, filtro) else null

        val sonos = lerSePermitido(SleepSessionRecord::class)?.map { r ->
            val acordado = r.stages.filter { it.stage in ACORDADO }
                .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
            RegistroSono(
                id = "hc:${r.metadata.id}",
                inicio = r.startTime.toEpochMilli(),
                fim = r.endTime.toEpochMilli(),
                minutosAcordado = acordado.toInt(),
                dia = dia(r.endTime, r.endZoneOffset).toString(),
                origem = Origem.HEALTH_CONNECT,
                referenciaOrigem = r.metadata.dataOrigin.packageName,
                sal = HashRegistro.novoSal(),
            ).comHash()
        }
        val aguas = lerSePermitido(HydrationRecord::class)?.map { r ->
            RegistroAgua(
                id = "hc:${r.metadata.id}",
                instante = r.startTime.toEpochMilli(),
                dia = dia(r.startTime, r.startZoneOffset).toString(),
                ml = r.volume.inMilliliters.roundToInt(),
                origem = Origem.HEALTH_CONNECT,
                referenciaOrigem = r.metadata.dataOrigin.packageName,
                sal = HashRegistro.novoSal(),
            ).comHash()
        }
        val alimentos = lerSePermitido(NutritionRecord::class)?.map { r ->
            RegistroAlimento(
                id = "hc:${r.metadata.id}",
                instante = r.startTime.toEpochMilli(),
                dia = dia(r.startTime, r.startZoneOffset).toString(),
                refeicao = when (r.mealType) {
                    MealType.MEAL_TYPE_BREAKFAST -> TipoRefeicao.CAFE_DA_MANHA
                    MealType.MEAL_TYPE_LUNCH -> TipoRefeicao.ALMOCO
                    MealType.MEAL_TYPE_DINNER -> TipoRefeicao.JANTAR
                    MealType.MEAL_TYPE_SNACK -> TipoRefeicao.LANCHE
                    else -> TipoRefeicao.pelaHora(r.startTime.atZone(r.startZoneOffset ?: fuso).hour)
                },
                nome = r.name ?: "Refeição importada",
                gramas = null,
                nutrientes = buildMap {
                    r.energy?.let { put(Nutriente.ENERGIA, it.inKilocalories) }
                    r.protein?.let { put(Nutriente.PROTEINA, it.inGrams) }
                    r.totalCarbohydrate?.let { put(Nutriente.CARBOIDRATO, it.inGrams) }
                    r.totalFat?.let { put(Nutriente.GORDURA, it.inGrams) }
                    r.dietaryFiber?.let { put(Nutriente.FIBRA, it.inGrams) }
                    r.calcium?.let { put(Nutriente.CALCIO, it.inMilligrams) }
                    r.iron?.let { put(Nutriente.FERRO, it.inMilligrams) }
                    r.sodium?.let { put(Nutriente.SODIO, it.inMilligrams) }
                },
                origem = Origem.HEALTH_CONNECT,
                referenciaOrigem = r.metadata.dataOrigin.packageName,
                sal = HashRegistro.novoSal(),
            ).comHash()
        }
        return LeituraSaude(desde, alimentos, aguas, sonos)
    }

    private suspend fun <T : Record> lerTudo(tipo: KClass<T>, filtro: TimeRangeFilter): List<T> = buildList {
        var pagina: String? = null
        do {
            val resposta = cliente().readRecords(ReadRecordsRequest(tipo, filtro, pageToken = pagina))
            addAll(resposta.records)
            pagina = resposta.pageToken
        } while (!pagina.isNullOrEmpty())
    }

    private fun cliente() = HealthConnectClient.getOrCreate(contexto)

    companion object {
        private const val DIAS = 30L
        private val ACORDADO = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )
        val PERMISSOES = setOf(
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(HydrationRecord::class),
            HealthPermission.getReadPermission(NutritionRecord::class),
        )
    }
}
