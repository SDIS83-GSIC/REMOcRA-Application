package remocra.usecase.pei

import jakarta.inject.Inject
import jakarta.inject.Provider
import remocra.GlobalConstants
import remocra.app.AppSettings
import remocra.app.DataCacheProvider
import remocra.app.ParametresProvider
import remocra.data.PeiForCalculDispoData
import remocra.data.enums.CodeSdis
import remocra.data.enums.ParametreEnum
import remocra.db.AnomalieRepository
import remocra.db.CalculDispoRepository
import remocra.db.IndisponibiliteTemporaireRepository
import remocra.db.PoidsAnomalieRepository
import remocra.db.VisiteRepository
import remocra.db.jooq.remocra.enums.Disponibilite
import remocra.db.jooq.remocra.enums.TypePei
import remocra.db.jooq.remocra.tables.pojos.Anomalie
import remocra.db.jooq.remocra.tables.pojos.Diametre
import remocra.db.jooq.remocra.tables.pojos.Nature
import remocra.db.jooq.remocra.tables.pojos.Reservoir
import remocra.usecase.AbstractUseCase
import java.util.UUID

data class DisponibiliteResult(
    val terrestre: Disponibilite,
    val hbe: Disponibilite? = null,
)

/**
 * But du usecase (pour l'instant) : tabula rasa sur les anomalies système, recalcul des ano système, mise à jour du statut de disponibilité du PEI.
 * Doit être morcelé (morcelable) afin de s'intégrer dans l'enregistrement transactionnel d'un PEI.
 */
class CalculDispoUseCase @Inject constructor(
    private val appSettings: AppSettings,
    private val dataCacheProvider: DataCacheProvider,
    private val calculDispoRepository: CalculDispoRepository,
    private val visiteRepository: VisiteRepository,
    private val poidsAnomalieRepository: PoidsAnomalieRepository,
    private val anomalieRepository: AnomalieRepository,
    private val indisponibiliteTemporaireRepository: IndisponibiliteTemporaireRepository,
    private val parametreProvider: Provider<ParametresProvider>,
) : AbstractUseCase() {

    private fun getAnomalieIdFromCode(code: String): UUID {
        return (dataCacheProvider.getAnomalies().values).find { ano -> ano.anomalieCode == code }!!.anomalieId
    }

    private fun deleteAnomaliesDebitPression(pei: PeiForCalculDispoData) {
        // On récupère l'ID de chaque anomalie système à supprimer
        val anomalieASupprIds = TypePredicatDispo.entries.map { it.name }.map { codeAno -> getAnomalieIdFromCode(codeAno) }

        calculDispoRepository.deleteAnomalies(pei.peiId, anomalieASupprIds)
    }

    private fun insertAnomaliesDebitPression(pei: PeiForCalculDispoData, anomaliesIds: Collection<UUID>) {
        calculDispoRepository.insertAnomaliesSysteme(pei.peiId, anomaliesIds)
    }

    private fun checkDiametreId(pei: PeiForCalculDispoData) {
        requireNotNull(pei.diametreId) { "Pas de diamètre pour le calcul de dispo" }
    }

    private fun checkReservoirId(pei: PeiForCalculDispoData) {
        requireNotNull(pei.reservoirId) { "Pas de réservoir pour le calcul de dispo" }
    }

    /**
     * Garantit que l'objet PEI a bien son objet *diametre* chargé, soit parce qu'il l'est déjà, soit en le faisant au travers du *peiDiametreId*
     * Modifie le paramètre d'entrée *pei* pour éviter tout appel ultérieur
     * @return Diametre
     */
    private fun ensureDiametre(pei: PeiForCalculDispoData): Diametre {
        checkDiametreId(pei)
        if (pei.diametre == null) {
            pei.diametre = dataCacheProvider.getDiametres()[pei.diametreId!!] as Diametre
        }
        return pei.diametre!!
    }

    /**
     * Garantit que l'objet PEI a bien son objet *reservoir* chargé, soit parce qu'il l'est déjà, soit en le faisant au travers du *reservoirId*
     * Modifie le paramètre d'entrée *pei* pour éviter tout appel ultérieur
     * @return Reservoir
     */
    private fun ensureReservoir(pei: PeiForCalculDispoData): Reservoir {
        checkReservoirId(pei)
        if (pei.reservoir == null) {
            pei.reservoir = dataCacheProvider.getReservoirs()[pei.reservoirId!!] as Reservoir
        }
        return pei.reservoir!!
    }

    /**
     * Garantit que l'objet PEI a bien son objet *nature* chargé, soit parce qu'il l'est déjà, soit en le faisant au travers du *peiNatureId*
     * Modifie le paramètre d'entrée *pei* pour éviter tout appel ultérieur
     * @return Nature
     */
    private fun ensureNature(pei: PeiForCalculDispoData): Nature {
        if (pei.nature == null) {
            pei.nature = dataCacheProvider.getNatures()[pei.peiNatureId] as Nature
        }
        return pei.nature!!
    }

    fun execute(pei: PeiForCalculDispoData): DisponibiliteResult {
        deleteAnomaliesDebitPression(pei)
        val anomaliesDebitPression = computeAnomaliesDebitPression(pei)
        insertAnomaliesDebitPression(pei, anomaliesDebitPression)

        // Si le PEI a une IT en cours, il est indispo de toute façon
        if (hasIndispoTemporaires(pei)) {
            return DisponibiliteResult(
                terrestre = Disponibilite.INDISPONIBLE,
                hbe = Disponibilite.INDISPONIBLE,
            )
        }

        // Si on n'a pas une visite de réception + ROI, le PEI est indispo si le paramètre l'exige
        if (parametreProvider.get().getParametreBoolean(ParametreEnum.RECEPTION_RECO_INIT_OBLIGATOIRE.name) == true &&
            !visiteRepository.hasRecepAndROI(pei.peiId)
        ) {
            return DisponibiliteResult(
                terrestre = Disponibilite.INDISPONIBLE,
                hbe = Disponibilite.INDISPONIBLE,
            )
        }

        // on a besoin de la dernière visite :
        val lastVisite = visiteRepository.getLastVisite(pei.peiId)
        val allAnomalies = anomalieRepository.getAllById()
        val anomaliesDerniereVisite: List<Anomalie> = lastVisite?.let {
            visiteRepository.getAnomaliesFromVisite(lastVisite.visiteId).map {
                @SuppressWarnings(
                    "kotlin:S6611",
                )
                allAnomalies[it]!!
            }
        }
            ?: listOf()

        // On construit un set contenant toutes les anomalies possibles
        val setGlobalAnomalies: MutableSet<Anomalie> = mutableSetOf()

        if (anomaliesDebitPression.isNotEmpty()) {
            setGlobalAnomalies.addAll(
                anomaliesDebitPression.map {
                    @SuppressWarnings(
                        "kotlin:S6611",
                    )
                    allAnomalies[it]!!
                },
            )
        }
        if (anomaliesDerniereVisite.isNotEmpty()) {
            setGlobalAnomalies.addAll(anomaliesDerniereVisite)
        }

        if (setGlobalAnomalies.isNotEmpty()) {
            // On va chercher les poids des anomalies concernées
            val poidsAnomalies = poidsAnomalieRepository.getPoidsAnomalies(setGlobalAnomalies.map { it.anomalieId }, pei.peiNatureId)

            // Calcul pour terrestre
            val noteTerrestre = setGlobalAnomalies.mapNotNull { ano ->
                val poidsAno = poidsAnomalies.find { poidsAno -> poidsAno.poidsAnomalieAnomalieId == ano.anomalieId }
                ano.anomaliePoidsAnomalieSystemeValIndispoTerrestre
                    ?: poidsAno?.poidsAnomalieValIndispoTerrestre
            }.reduceOrNull { acc, next -> acc.plus(next) } ?: 0

            // Calcul pour HBE
            val noteHbe = setGlobalAnomalies.mapNotNull { ano ->
                val poidsAno = poidsAnomalies.find { poidsAno -> poidsAno.poidsAnomalieAnomalieId == ano.anomalieId }
                ano.anomaliePoidsAnomalieSystemeValIndispoHbe
                    ?: poidsAno?.poidsAnomalieValIndispoHbe
            }.reduceOrNull { acc, next -> acc.plus(next) } ?: 0

            val disponibiliteTerrestre = when {
                noteTerrestre >= 5 -> Disponibilite.INDISPONIBLE
                setGlobalAnomalies.any { it.anomalieRendNonConforme } || isNatureSpecialeSdis38(pei) -> Disponibilite.NON_CONFORME
                else -> Disponibilite.DISPONIBLE
            }

            // Pour HBE
            val disponibiliteHbe = when {
                pei.penaEquipeHbe != true || noteHbe >= 5 -> Disponibilite.INDISPONIBLE
                setGlobalAnomalies.any { it.anomalieRendNonConforme } || isNatureSpecialeSdis38(pei) -> Disponibilite.NON_CONFORME
                else -> Disponibilite.DISPONIBLE
            }

            return DisponibiliteResult(terrestre = disponibiliteTerrestre, hbe = disponibiliteHbe)
        }

        // Si pas d'anomalies
        return if (isNatureSpecialeSdis38(pei)) {
            // SDIS38 spécial : NON_CONFORME par défaut
            DisponibiliteResult(
                terrestre = Disponibilite.NON_CONFORME,
                hbe = if (pei.penaEquipeHbe == true) Disponibilite.NON_CONFORME else Disponibilite.INDISPONIBLE,
            )
        } else {
            // Logique standard : DISPONIBLE
            DisponibiliteResult(
                terrestre = Disponibilite.DISPONIBLE,
                hbe = if (pei.penaEquipeHbe == true) Disponibilite.DISPONIBLE else Disponibilite.INDISPONIBLE,
            )
        }
    }

    /**
     * Retourne VRAI si le PEI a au moins une IT en cours au moment de la requête, FAUX sinon
     */
    private fun hasIndispoTemporaires(pei: PeiForCalculDispoData): Boolean {
        return indisponibiliteTemporaireRepository.hasPeiIndisponibiliteTemporaire(pei.peiId)
    }

    /**
     * Fonction permettant de calculer les anomalies liées au débit / pression d'un PEI (=anomalies "système")
     *
     */
    private fun computeAnomaliesDebitPression(pei: PeiForCalculDispoData): Set<UUID> {
        val naturePei = ensureNature(pei)

        val mapPredicats: MutableMap<TypePredicatDispo, Boolean> = mutableMapOf()

        if (TypePei.PIBI == naturePei.natureTypePei) {
            mapPredicats[TypePredicatDispo.PRESSION_INSUFF] = isPressionInsuffisante(pei)
            mapPredicats[TypePredicatDispo.PRESSION_NON_CONFORME] = isPressionNonConforme(pei)
            mapPredicats[TypePredicatDispo.PRESSION_TROP_ELEVEE] = isPressionTropElevee(pei)

            mapPredicats[TypePredicatDispo.PRESSION_DYN_INSUFF] = isPressionDynamiqueInsuffisante(pei)
            mapPredicats[TypePredicatDispo.PRESSION_DYN_NON_CONFORME] = isPressionDynamiqueNonConforme(pei)
            mapPredicats[TypePredicatDispo.PRESSION_DYN_TROP_ELEVEE] = isPressionDynamiqueTropElevee(pei)

            mapPredicats[TypePredicatDispo.DEBIT_INSUFF] = isDebitInsuffisant(pei)
            mapPredicats[TypePredicatDispo.DEBIT_NON_CONFORME] = isDebitNonConforme(pei)
            mapPredicats[TypePredicatDispo.DEBIT_TROP_ELEVE] = isDebitTropEleve(pei)
        } else {
            mapPredicats[TypePredicatDispo.VOLUME_INSUFF] = isVolumeInsuffisant(pei)
            mapPredicats[TypePredicatDispo.VOLUME_NON_CONFORME] = isVolumeNonConforme(pei)
        }

        // On ne retourne que les prédicats retournant TRUE, sous forme d'ID d'anomalie pour insertion directe en base
        return mapPredicats.entries.filter { it.value }.map { getAnomalieIdFromCode(it.key.name) }.toSet()
    }

    private fun isPenaCapaciteNullOuInferieureA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.penaCapacite == null || pei.penaCapacite < seuil

    private fun isPenaCapaciteRenseigneeEtInferieureA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.penaCapacite != null && pei.penaCapacite < seuil

    private fun isPenaCapaciteRenseigneeEtDansIntervalle(pei: PeiForCalculDispoData, intervalle: IntRange): Boolean {
        val capacite = pei.penaCapacite
        return capacite != null && capacite in intervalle
    }

    private fun isPenaCapaciteNullOuDansIntervalle(pei: PeiForCalculDispoData, intervalle: IntRange): Boolean {
        val capacite = pei.penaCapacite
        return capacite == null || capacite in intervalle
    }

    private fun isVolumeInsuffisant(pei: PeiForCalculDispoData): Boolean {
        if (pei.penaCapaciteIllimitee == true) {
            return false
        }

        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> pei.penaCapaciteIllimitee != true && isPenaCapaciteNullOuInferieureA(pei, 30)
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 ->
                pei.nature!!.natureCode == GlobalConstants.NATURE_22_PENA_ETUDE || // Si PEI en étude, alors indispo
                    isPenaCapaciteNullOuInferieureA(pei, 30)
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> {
                if (isPenaCapaciteRenseigneeEtInferieureA(pei, 60)) {
                    return true
                }
                if (
                    pei.nature!!.natureCode == GlobalConstants.NATURE_PEA &&
                    isPenaCapaciteNullOuInferieureA(pei, 60)
                ) {
                    return true
                }

                return false
            }

            CodeSdis.SDIS_42 -> pei.penaCapacite?.let { it < 2 } ?: (pei.nature?.natureCode != GlobalConstants.NATURE_42_POTEAU_RELAIS)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> isPenaCapaciteRenseigneeEtInferieureA(pei, 60)
            CodeSdis.SDIS_56 -> isPenaCapaciteNullOuInferieureA(pei, 30)
            CodeSdis.SDIS_58 -> isPenaCapaciteRenseigneeEtInferieureA(pei, 15)
            CodeSdis.SDIS_59 ->
                if (isNatureConcerned59(pei)) {
                    isPenaCapaciteRenseigneeEtInferieureA(pei, 30)
                } else {
                    false
                }
            CodeSdis.SDIS_61 -> isPenaCapaciteRenseigneeEtInferieureA(pei, 30)
            CodeSdis.SDIS_62 ->
                if (isNatureConcerned62(pei)) {
                    isPenaCapaciteRenseigneeEtInferieureA(pei, 30)
                } else {
                    false
                }
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> false
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> false
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> isPenaCapaciteNullOuInferieureA(pei, 60)
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> isPenaCapaciteRenseigneeEtInferieureA(pei, 10)
        }
    }

    private fun isVolumeNonConforme(pei: PeiForCalculDispoData): Boolean {
        if (pei.penaCapaciteIllimitee == true) {
            return false
        }

        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> isPenaCapaciteRenseigneeEtDansIntervalle(pei, 61..<100)
            CodeSdis.SDIS_38 -> !isNatureSpecialeSdis38(pei) && (pei.penaCapaciteIncertaine == true || isPenaCapaciteRenseigneeEtInferieureA(pei, 30))
            CodeSdis.SDIS_39 -> isPenaCapaciteRenseigneeEtDansIntervalle(pei, 60..119)
            CodeSdis.SDIS_42 -> pei.penaCapaciteIncertaine == true || isPenaCapaciteRenseigneeEtInferieureA(pei, 30)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> isPenaCapaciteNullOuDansIntervalle(pei, 60..<100)
            CodeSdis.SDIS_56 -> false
            CodeSdis.SDIS_58 -> isPenaCapaciteRenseigneeEtDansIntervalle(pei, 16..29)
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 -> false
            CodeSdis.SDIS_62 -> isNatureConcerned62(pei) && pei.penaCapacite == null
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> false
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> false
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> isPenaCapaciteRenseigneeEtDansIntervalle(pei, 60..119)
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> isPenaCapaciteRenseigneeEtDansIntervalle(pei, 10..29)
        }
    }

    private fun isPressionInsuffisante(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> isPressionNullOuInferieureA(pei, 1.0)
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> false
            CodeSdis.SDIS_38 -> !isNatureSpecialeSdis38(pei) && isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_39 -> isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_42 -> false
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> isPressionRenseigneeEtInferieureA(pei, 0.95)
            CodeSdis.SDIS_56 -> isPressionRenseigneeEtInferieureA(pei, 0.95)
            CodeSdis.SDIS_58 -> isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_59 ->
                if (isNatureConcerned59(pei)) {
                    isPressionNullOuInferieureA(pei, 0.95)
                } else {
                    false
                }
            // TODO : solution temporaire en attente d'une évolution
            CodeSdis.SDIS_61 -> { (pei.pression == null && pei.debit == null) || (pei.pression != null && pei.pression < 1) }
            CodeSdis.SDIS_62 -> false
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> {
                if (isNaturePIBI(pei)) {
                    if (isPressionRenseigneeEtDansIntervalle(pei, 0.0..<1.0)) {
                        return true
                    }
                }

                return false
            }

            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_971 -> isPressionInsuffisanteDefault(pei)
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isPressionNonConforme(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> false
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> false
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> isPressionNullOuDansIntervalle(pei, 0.95..<1.0)
            CodeSdis.SDIS_56 -> isPressionNullOuDansIntervalle(pei, 0.95..<1.0)
            CodeSdis.SDIS_58 -> isPressionRenseigneeEtSuperieureA(pei, 8.0)
            CodeSdis.SDIS_59 ->
                if (isNatureConcerned59(pei)) {
                    isPressionRenseigneeEtDansIntervalle(pei, 0.95..<1.0)
                } else {
                    false
                }
            CodeSdis.SDIS_61 -> false
            CodeSdis.SDIS_62 -> false
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> false
            CodeSdis.SDIS_78 -> isPressionRenseigneeEtSuperieureA(pei, 0.0) &&
                isPressionRenseigneeEtInferieureA(pei, 1.0)
            CodeSdis.SDIS_83 -> false
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> false
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isPressionTropElevee(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> false
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> isPressionTropEleveeDefault(pei)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> isPressionRenseigneeEtSuperieureA(pei, 6.0)
            CodeSdis.SDIS_56 -> isPressionTropEleveeDefault(pei)
            CodeSdis.SDIS_58 -> false
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 -> isPressionRenseigneeEtSuperieureA(pei, 8.0)
            CodeSdis.SDIS_62 -> false
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> isPressionTropEleveeDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> isPressionTropEleveeDefault(pei)
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> isPressionRenseigneeEtSuperieureOuEgaleA(pei, 7.0)
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isPressionDynamiqueInsuffisante(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> isPressionDynamiqueRenseigneeEtInferieureA(pei, 1.0)
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> isPressionDynamiqueNullOuInferieureA(pei, 1.0) || pei.nature!!.natureCode == GlobalConstants.NATURE_22_PIBI_ETUDE // Si PEI en étude, alors indispo
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> {
                if (isNaturePIBI(pei)) {
                    if (isPressionDynamiqueRenseigneeEtInferieureA(pei, 0.6)) {
                        return true
                    }
                }

                return false
            }

            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> false
            CodeSdis.SDIS_56 -> isPressionDynamiqueRenseigneeEtInferieureA(pei, 0.95)
            CodeSdis.SDIS_58 -> false
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 -> false
            CodeSdis.SDIS_62 -> {
                if (isNatureConcerned62(pei)) {
                    if (isPressionDynamiqueRenseigneeEtInferieureA(pei, 0.6)) {
                        return true
                    }
                }
                false
            }
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> isPressionDynamiqueInsuffisanteDefault(pei)
            CodeSdis.SDIS_77 -> isPressionDynamiqueInsuffisanteDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> {
                if (isNaturePIBI(pei)) {
                    if (isPressionDynamiqueRenseigneeEtDansIntervalle(pei, 0.1..<1.0)) {
                        return true
                    }
                }

                return false
            }

            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> isPressionDynamiqueInsuffisanteDefault(pei)
            CodeSdis.SDIS_971 -> isPressionDynamiqueInsuffisanteDefault(pei)
            CodeSdis.SDIS_973 -> pei.pressionDynamique == null
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isPressionDynamiqueNonConforme(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> false
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> isPressionDynamiqueRenseigneeEtDansIntervalle(pei, 0.6..<1.0)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> false
            CodeSdis.SDIS_56 -> isPressionDynamiqueNullOuDansIntervalle(pei, 0.95..<1.0)
            CodeSdis.SDIS_58 -> false
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 -> false
            CodeSdis.SDIS_62 -> {
                if (isNatureConcerned62(pei)) {
                    if (isPressionDynamiqueNullOuDansIntervalle(pei, 0.6..<1.0)) {
                        return true
                    }
                }
                false
            }
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> isPressionDynamiqueRenseigneeEtDansIntervalle(pei, 1.0..<2.0)
            CodeSdis.SDIS_77 -> false
            CodeSdis.SDIS_78 -> isPressionDynamiqueRenseigneeEtSuperieureA(pei, 0.0) &&
                isPressionDynamiqueRenseigneeEtInferieureA(pei, 1.0)
            CodeSdis.SDIS_83 -> false
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> false
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isPressionDynamiqueTropElevee(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_09 -> isPressionDynamiqueRenseigneeEtSuperieureOuEgaleA(pei, 8.0)
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> isPressionDynamiqueRenseigneeEtSuperieureA(pei, 8.0)
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> isPressionDynamiqueTropEleveeDefault(pei)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> false
            CodeSdis.SDIS_56 -> isPressionDynamiqueTropEleveeDefault(pei)
            CodeSdis.SDIS_58 -> false
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 ->
                isPressionRenseigneeEtDansIntervalle(pei, 1.0..8.0) &&
                    isPressionDynamiqueRenseigneeEtSuperieureA(pei, 8.0)
            CodeSdis.SDIS_62 -> {
                if (isNatureConcerned62(pei)) {
                    if (isPressionDynamiqueRenseigneeEtSuperieureA(pei, 8.0)) {
                        return true
                    }
                }
                false
            }
            CodeSdis.SDIS_66 -> false
            // TODO choix à faire (avec le SDIS) : seuil à 10 ou à 16 ?
            CodeSdis.SDIS_71 -> isPressionDynamiqueRenseigneeEtSuperieureA(pei, 16.0)
            CodeSdis.SDIS_77 -> isPressionDynamiqueTropEleveeDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> isPressionDynamiqueTropEleveeDefault(pei)
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> isPressionDynamiqueRenseigneeEtSuperieureOuEgaleA(pei, 6.0)
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    private fun isDebitInsuffisant(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> isDebitNullOuInferieurA(pei, 30)
            CodeSdis.SDIS_09 -> isDebitRenseigneEtInferieurA(pei, 15)
            CodeSdis.SDIS_16 -> isDebitNullOuInferieurA(pei, 15)
            CodeSdis.SDIS_21 -> isDebitRenseigneEtInferieurA(pei, 27)
            CodeSdis.SDIS_22 -> {
                return if (pei.nature!!.natureCode == GlobalConstants.NATURE_22_PIBI_ETUDE) { // Si PEI en étude, alors indispo
                    true
                } else if (pei.diametreId == null) {
                    // Si le diamètre est null, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitNullOuInferieurA(pei, 27)
                } else if (isDiametre80(pei)) {
                    isDebitNullOuInferieurA(pei, 27)
                } else if (isDiametre100(pei)) {
                    isDebitNullOuInferieurA(pei, 30)
                } else if (isDiametre150(pei)) {
                    isDebitNullOuInferieurA(pei, 60)
                } else {
                    // Si le diamètre est autre que null/80/100/150, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitNullOuInferieurA(pei, 27)
                }
            }
            CodeSdis.SDIS_38 -> !isNatureSpecialeSdis38(pei) && isDebitNullOuInferieurA(pei, 15)
            CodeSdis.SDIS_39 -> isDebitNullOuInferieurA(pei, 30)
            CodeSdis.SDIS_42 -> pei.debit == null
            CodeSdis.SDIS_49 -> {
                if (isDebitNullOuInferieurA(pei, 30)) {
                    return true
                }

                false
            }
            CodeSdis.SDIS_53 -> {
                return if (pei.diametreId == null) {
                    // Si le diamètre est null, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitRenseigneEtInferieurA(pei, 27)
                } else if (isDiametre80(pei)) {
                    isDebitRenseigneEtInferieurA(pei, 27)
                } else if (isDiametre100(pei)) {
                    isDebitRenseigneEtInferieurA(pei, 54)
                } else if (isDiametre150(pei)) {
                    isDebitRenseigneEtInferieurA(pei, 62)
                } else {
                    // Si le diamètre est autre que null/80/100/150, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitRenseigneEtInferieurA(pei, 27)
                }
            }
            CodeSdis.SDIS_58 -> isDebitNullOuInferieurA(pei, 15)
            CodeSdis.SDIS_56 -> isDebitNullOuInferieurA(pei, 27)
            CodeSdis.SDIS_59 ->
                if (isNatureConcerned59(pei)) {
                    if (pei.debit == null) {
                        true
                    } else if (pei.debit < 15) {
                        pei.diametreId == null || isDiametre80(pei) || isDiametre100(pei)
                    } else if (pei.debit < 30) {
                        isDiametre150(pei)
                    } else {
                        false
                    }
                } else {
                    false
                }
            CodeSdis.SDIS_61 -> {
                // TODO : solution temporaire en attente d'une évolution
                if (pei.debit == null) {
                    return pei.pression == null || isPressionDynamiqueNullOuInferieureA(pei, 1.0)
                }
                if (isPressionDynamiqueNullOuInferieureOuEgaleA(pei, 8.0)) {
                    if (isPressionRenseigneeEtDansIntervalle(pei, 1.0..8.0)) {
                        return isDebitRenseigneEtInferieurA(pei, 30)
                    }
                }
                false
            }
            CodeSdis.SDIS_62 -> {
                if (isNatureConcerned62(pei)) {
                    if (isDebitRenseigneEtInferieurA(pei, 15)) {
                        return true
                    } else if (isDebitRenseigneEtDansIntervalle(pei, 15..<25)) {
                        return peiHasAnomalie62(pei)
                    }
                }
                false
            }
            CodeSdis.SDIS_66 -> isDebitRenseigneEtInferieurA(pei, 30)
            CodeSdis.SDIS_71 -> {
                if (pei.diametreId == null || listOf(GlobalConstants.DIAMETRE_80, GlobalConstants.DIAMETRE_100).contains(ensureDiametre(pei).diametreCode) &&
                    isDebitRenseigneEtInferieurA(pei, 30)
                ) {
                    return true
                } else if (isDiametre150(pei) &&
                    isDebitRenseigneEtInferieurA(pei, 60)
                ) {
                    return true
                }
                return false
            }
            CodeSdis.SDIS_77 -> isDebitInsuffisantDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> isDebitInsuffisantDefault(pei)
            CodeSdis.SDIS_89 -> isDebitRenseigneEtInferieurA(pei, 15)
            CodeSdis.SDIS_95 -> {
                if (pei.diametreId == null) {
                    return false
                }
                if (isDiametre80(pei)) {
                    if (isDebitRenseigneEtInferieurA(pei, 15)) {
                        return true
                    }
                }
                if (isDiametre100(pei)) {
                    if (isDebitRenseigneEtInferieurA(pei, 30)) {
                        return true
                    }
                }
                if (isDiametre150(pei)) {
                    if (isDebitRenseigneEtInferieurA(pei, 60)) {
                        return true
                    }
                }
                return false
            }
            CodeSdis.SDIS_971 -> isDebitNullOuInferieurA(pei, 30)
            CodeSdis.SDIS_973 -> isDebitNullOuInferieurA(pei, 30)
            CodeSdis.BSPP -> isDebitRenseigneEtInferieurA(pei, 60)
            CodeSdis.SDMIS -> false
        }
    }

    private fun isDebitNonConforme(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> {
                // Cas du diamètre NULL à gérer avant que ça puisse planter
                if (pei.diametreId == null && isDebitRenseigneEtDansIntervalle(pei, 30..59)) {
                    return true
                }
                val diametre = ensureDiametre(pei)
                // Un débit à NULL entrainera un DEBIT_INSUFF, donc non traité ici
                if (pei.debit == null) {
                    return false
                }
                if (GlobalConstants.DIAMETRE_100 == diametre.diametreCode) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 30..59)) {
                        return true
                    }
                } else if (GlobalConstants.DIAMETRE_150 == diametre.diametreCode) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 30..119)) {
                        return true
                    }
                }
                return false
            }
            CodeSdis.SDIS_09 -> isDebitRenseigneEtDansIntervalle(pei, 15..29)
            CodeSdis.SDIS_16 -> isDebitRenseigneEtDansIntervalle(pei, 15..29)
            CodeSdis.SDIS_21 -> {
                // Sans diamètre, on applique la règle ayant le plus grand handicap opérationnel (Ø 150)
                val intervalle = when {
                    pei.diametreId == null || isDiametre150(pei) -> 27..108
                    isDiametre100(pei) -> 27..53
                    else -> 27..29
                }
                isDebitRenseigneEtDansIntervalle(pei, intervalle)
            }
            CodeSdis.SDIS_22 -> {
                return if (pei.diametreId == null) {
                    // Si le diamètre est null, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitRenseigneEtDansIntervalle(pei, 27..<30)
                } else if (isDiametre80(pei)) {
                    isDebitRenseigneEtDansIntervalle(pei, 27..<30)
                } else if (isDiametre100(pei)) {
                    isDebitRenseigneEtDansIntervalle(pei, 30..<54)
                } else if (isDiametre150(pei)) {
                    isDebitRenseigneEtDansIntervalle(pei, 60..<105)
                } else {
                    // Si le diamètre est autre que null/80/100/150, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitRenseigneEtDansIntervalle(pei, 27..<30)
                }
            }
            CodeSdis.SDIS_38 -> !isNatureSpecialeSdis38(pei) && isDebitRenseigneEtDansIntervalle(pei, 15..29)
            CodeSdis.SDIS_39 -> isDebitRenseigneEtDansIntervalle(pei, 30..59)
            CodeSdis.SDIS_42 -> isDebitRenseigneEtInferieurA(pei, 30)
            CodeSdis.SDIS_49 -> {
                if (isDiametre100(pei) && isDebitRenseigneEtDansIntervalle(pei, 30..59)) {
                    return true
                } else if (isDiametre150(pei) && isDebitRenseigneEtDansIntervalle(pei, 30..119)) {
                    return true
                }

                false
            }
            CodeSdis.SDIS_53 -> {
                return if (pei.diametreId == null) {
                    // Si le diamètre est null, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitNullOuDansIntervalle(pei, 27..<30)
                } else if (isDiametre80(pei)) {
                    isDebitNullOuDansIntervalle(pei, 27..<30)
                } else if (isDiametre100(pei)) {
                    isDebitNullOuDansIntervalle(pei, 54..<60)
                } else if (isDiametre150(pei)) {
                    isDebitNullOuDansIntervalle(pei, 62..<105)
                } else {
                    // Si le diamètre est autre que null/80/100/150, on applique la règle ayant le plus grand handicap opérationnel = Ø 80
                    isDebitNullOuDansIntervalle(pei, 27..<30)
                }
            }
            CodeSdis.SDIS_58 -> isDebitRenseigneEtDansIntervalle(pei, 15..29)
            CodeSdis.SDIS_56 -> when (pei.debit) {
                in 27..<30 ->
                    pei.diametreId == null || isDiametre80(pei)
                in 27..<60 ->
                    isDiametre100(pei)
                in 27..<120 ->
                    isDiametre150(pei)
                else ->
                    false
            }
            CodeSdis.SDIS_59 ->
                if (isNatureConcerned59(pei)) {
                    when (pei.debit) {
                        in 15..<30 ->
                            pei.diametreId == null || isDiametre80(pei) || isDiametre100(pei)
                        in 30..<60 ->
                            isDiametre150(pei)
                        else ->
                            false
                    }
                } else {
                    false
                }
            CodeSdis.SDIS_61 -> {
                if (isDiametre100(pei) &&
                    isConditionPressionSdis61(pei) &&
                    isDebitRenseigneEtDansIntervalle(pei, 30..<60)
                ) {
                    return true
                } else if (isDiametre150(pei) &&
                    isConditionPressionSdis61(pei) &&
                    isDebitRenseigneEtDansIntervalle(pei, 30..<120)
                ) {
                    return true
                }
                return false
            }
            CodeSdis.SDIS_62 -> {
                if (isNatureConcerned62(pei)) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 15..<25)) {
                        !peiHasAnomalie62(pei)
                    } else {
                        val diametre = pei.diametreId
                        when {
                            diametre == null -> {
                                if (isNatureBI(pei)) {
                                    isDebitNullOuDansIntervalle(pei, 25..<45)
                                } else {
                                    (pei.debit == null)
                                }
                            }
                            isDiametre100(pei) -> isDebitNullOuDansIntervalle(pei, 25..<45)
                            isDiametre150(pei) -> isDebitNullOuDansIntervalle(pei, 25..<60)
                            isNatureBI(pei) -> isDebitNullOuDansIntervalle(pei, 25..<45)
                            else -> pei.debit == null
                        }
                    }
                } else {
                    false
                }
            }
            CodeSdis.SDIS_66 -> isDebitRenseigneEtDansIntervalle(pei, 30..59)
            CodeSdis.SDIS_71 -> {
                if (pei.diametreId == null || isDiametre100(pei) &&
                    isDebitRenseigneEtDansIntervalle(pei, 30..59)
                ) {
                    return true
                } else if (isDiametre150(pei) &&
                    isDebitRenseigneEtDansIntervalle(pei, 60..119)
                ) {
                    return true
                }
                return false
            }
            CodeSdis.SDIS_77 -> isDebitNonConformeDefault(pei)
            CodeSdis.SDIS_78 -> isDebitRenseigneEtDansIntervalle(pei, 1..44)
            CodeSdis.SDIS_83 -> isDebitNonConformeDefault(pei)
            CodeSdis.SDIS_89 -> isDebitRenseigneEtDansIntervalle(pei, 15..29)
            CodeSdis.SDIS_95 -> {
                if (pei.diametre == null) {
                    return false
                }
                if (isDiametre80(pei)) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 15..29)) {
                        return true
                    }
                }
                if (isDiametre100(pei)) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 30..59)) {
                        return true
                    }
                }
                if (isDiametre150(pei)) {
                    if (isDebitRenseigneEtDansIntervalle(pei, 60..119)) {
                        return true
                    }
                }
                return false
            }
            CodeSdis.SDIS_971 -> {
                return if (pei.diametreId == null) {
                    false
                } else if (isDiametre100(pei)) {
                    isDebitRenseigneEtDansIntervalle(pei, 30..59)
                } else if (isDiametre150(pei)) {
                    isDebitRenseigneEtDansIntervalle(pei, 30..119)
                } else {
                    false
                }
            }
            CodeSdis.SDIS_973 -> isDebitRenseigneEtDansIntervalle(pei, 30..<60)
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> isDebitRenseigneEtInferieurA(pei, 30)
        }
    }

    private fun isDebitTropEleve(pei: PeiForCalculDispoData): Boolean {
        return when (appSettings.codeSdis) {
            CodeSdis.SDIS_01 -> false
            CodeSdis.SDIS_16 -> false
            CodeSdis.SDIS_09 -> false
            CodeSdis.SDIS_21 -> false
            CodeSdis.SDIS_22 -> false
            CodeSdis.SDIS_38 -> false
            CodeSdis.SDIS_39 -> false
            CodeSdis.SDIS_42 -> isDebitRenseigneEtSuperieurA(pei, 500)
            CodeSdis.SDIS_49 -> false
            CodeSdis.SDIS_53 -> false
            CodeSdis.SDIS_56 -> false
            CodeSdis.SDIS_58 -> false
            CodeSdis.SDIS_59 -> false
            CodeSdis.SDIS_61 -> {
                if (isDiametre80(pei) && isPressionsBetween1And8(pei) &&
                    isDebitRenseigneEtSuperieurOuEgalA(pei, 90)
                ) {
                    return true
                } else if (isDiametre100(pei) && isPressionsBetween1And8(pei) &&
                    isDebitRenseigneEtSuperieurOuEgalA(pei, 150)
                ) {
                    return true
                } else if (isDiametre150(pei) && isPressionsBetween1And8(pei) &&
                    isDebitRenseigneEtSuperieurOuEgalA(pei, 270)
                ) {
                    return true
                }
                return false
            }
            CodeSdis.SDIS_62 -> false
            CodeSdis.SDIS_66 -> false
            CodeSdis.SDIS_71 -> false
            CodeSdis.SDIS_77 -> isDebitTropEleveDefault(pei)
            CodeSdis.SDIS_78 -> false
            CodeSdis.SDIS_83 -> isDebitTropEleveDefault(pei)
            CodeSdis.SDIS_89 -> false
            CodeSdis.SDIS_95 -> false
            CodeSdis.SDIS_971 -> false
            CodeSdis.SDIS_973 -> false
            CodeSdis.BSPP -> false
            CodeSdis.SDMIS -> false
        }
    }

    /**
     * Enumération de toutes les "anomalies système" pouvant influer sur la disponibilité d'un PEI.
     */
    enum class TypePredicatDispo() {
        PRESSION_INSUFF,
        PRESSION_NON_CONFORME,
        PRESSION_TROP_ELEVEE,

        PRESSION_DYN_INSUFF,
        PRESSION_DYN_NON_CONFORME,
        PRESSION_DYN_TROP_ELEVEE,

        DEBIT_INSUFF,
        DEBIT_NON_CONFORME,
        DEBIT_TROP_ELEVE,

        // Pour les PENA
        VOLUME_INSUFF,
        VOLUME_NON_CONFORME,
    }

    /**
     * Retourne TRUE si le diamètre (non null) est du 80
     */
    private fun isDiametre80(pei: PeiForCalculDispoData) =
        GlobalConstants.DIAMETRE_80 == ensureDiametre(pei).diametreCode

    /**
     * Retourne TRUE si le diamètre (non null) est du 150
     */
    private fun isDiametre150(pei: PeiForCalculDispoData) =
        GlobalConstants.DIAMETRE_150 == ensureDiametre(pei).diametreCode

    /**
     * Retourne TRUE si le diamètre (non null) est du 100
     */
    private fun isDiametre100(pei: PeiForCalculDispoData) =
        GlobalConstants.DIAMETRE_100 == ensureDiametre(pei).diametreCode

    /**
     * Retourne TRUE si le PEI est de nature 'PI' ou 'BI'
     */
    private fun isNaturePIBI(pei: PeiForCalculDispoData) =
        listOf(GlobalConstants.NATURE_PI, GlobalConstants.NATURE_BI).contains(ensureNature(pei).natureCode)

    /**
     * Retourne TRUE si le PEI est de nature 'PI'
     */
    private fun isNaturePI(pei: PeiForCalculDispoData) =
        GlobalConstants.NATURE_PI == ensureNature(pei).natureCode

    /**
     * Retourne TRUE si le PEI est de nature 'BI'
     */
    private fun isNatureBI(pei: PeiForCalculDispoData) =
        GlobalConstants.NATURE_BI == ensureNature(pei).natureCode

    /**
     * Retourne TRUE si le PEI est d'une nature spéciale pour le SDIS 38
     */
    private fun isNatureSpecialeSdis38(pei: PeiForCalculDispoData): Boolean {
        if (appSettings.codeSdis != CodeSdis.SDIS_38) return false
        val nature = ensureNature(pei)
        return nature.natureCode in listOf(
            GlobalConstants.NATURE_38_RESEAU_PRODUCTION_NEIGE,
            GlobalConstants.NATURE_38_RESEAU_IRRIGATION,
        )
    }

    /**
     * Retourne TRUE si le PEI est d'une nature différente des suivantes (SDIS 59) :
     * 'ALI_PR', 'ALI_COND', 'REFL_COND', 'REFL_PR'
     */
    private fun isNatureConcerned59(pei: PeiForCalculDispoData): Boolean {
        // SDIS 59 -  Ces natures de PEI ne sont pas concernées par les anomalies automatiques
        return !listOf(GlobalConstants.NATURE_59_ALIMENTATION_POTEAU_RELAIS, GlobalConstants.NATURE_59_ALIMENTATION_DE_CONDUITE, GlobalConstants.NATURE_59_REFOULEMENT_DE_CONDUITE, GlobalConstants.NATURE_59_POTEAU_RELAIS).contains(ensureNature(pei).natureCode)
    }

    /**
     * Retourne TRUE si le PEI est d'une nature différente des suivantes (SDIS 62) :
     * 'BI_ASPI', 'PIA', 'PI_ASP', 'PI_RELAIS', 'PASP', 'RES_AERIENNE'
     */
    private fun isNatureConcerned62(pei: PeiForCalculDispoData): Boolean {
        // SDIS 62 -  Ces natures de PEI ne sont pas concernées par les anomalies automatiques
        return !listOf(
            GlobalConstants.NATURE_62_BOUCHE_D_ASPIRATION,
            GlobalConstants.NATURE_62_POTEAU_D_IRRIGATION_AGRICOLE,
            GlobalConstants.NATURE_62_POTEAU_D_ASPIRATION,
            GlobalConstants.NATURE_62_POTEAU_RELAIS,
            GlobalConstants.NATURE_62_PUISARD_D_ASPIRATION,
            GlobalConstants.NATURE_62_RESERVE_AERIENNE,
        ).contains(ensureNature(pei).natureCode)
    }

    /**
     * Retourne TRUE si le PEI a l'anomalie 'PENA_800' (SDIS 62) :
     * PENA Inexistant à moins de 800 mètres
     */
    private fun peiHasAnomalie62(pei: PeiForCalculDispoData): Boolean {
        // SDIS 62 - La présence de cette anomalie peut, dans certain cas, rendre indisponible
        return anomalieRepository.isAnomalieAssigned(pei.peiId, GlobalConstants.ANOMALIE_62_CITERNE_A_PLUS_800M)
    }

    /**
     * Règle par défaut pour savoir si la pression est considérée comme insuffisante
     */
    private fun isPressionInsuffisanteDefault(pei: PeiForCalculDispoData) =
        isPressionNullOuInferieureA(pei, 1.0)

    private fun isPressionRenseigneeEtInferieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean =
        pei.pression != null && pei.pression < seuil

    private fun isPressionNullOuInferieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pression == null || pei.pression < seuil
    }
    private fun isPressionRenseigneeEtSuperieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean =
        pei.pression != null && pei.pression > seuil

    private fun isPressionRenseigneeEtDansIntervalle(pei: PeiForCalculDispoData, intervalle: OpenEndRange<Double>): Boolean =
        pei.pression != null && pei.pression in intervalle

    private fun isPressionNullOuDansIntervalle(pei: PeiForCalculDispoData, intervalle: OpenEndRange<Double>): Boolean =
        pei.pression == null || pei.pression in intervalle

    private fun isPressionRenseigneeEtDansIntervalle(pei: PeiForCalculDispoData, intervalle: ClosedRange<Double>): Boolean =
        pei.pression != null && pei.pression in intervalle

    private fun isPressionRenseigneeEtSuperieureOuEgaleA(pei: PeiForCalculDispoData, seuil: Double): Boolean =
        pei.pression != null && pei.pression >= seuil

    private fun isDebitRenseigneEtInferieurA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.debit != null && pei.debit < seuil

    private fun isDebitNullOuInferieurA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.debit == null || pei.debit < seuil

    private fun isDebitRenseigneEtDansIntervalle(pei: PeiForCalculDispoData, intervalle: IntRange): Boolean =
        pei.debit != null && pei.debit in intervalle

    private fun isDebitNullOuDansIntervalle(pei: PeiForCalculDispoData, intervalle: IntRange): Boolean =
        pei.debit == null || pei.debit in intervalle

    private fun isDebitRenseigneEtSuperieurOuEgalA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.debit != null && pei.debit >= seuil

    private fun isDebitRenseigneEtSuperieurA(pei: PeiForCalculDispoData, seuil: Int): Boolean =
        pei.debit != null && pei.debit > seuil

    /**
     * Règle par défaut pour savoir si la pression est considérée comme trop élevée
     */
    private fun isPressionTropEleveeDefault(pei: PeiForCalculDispoData): Boolean =
        isNaturePIBI(pei) && isPressionRenseigneeEtSuperieureA(pei, 16.0)

    /**
     * Règle par défaut pour savoir si la pression dynamique est considérée comme insuffisante
     */
    private fun isPressionDynamiqueInsuffisanteDefault(pei: PeiForCalculDispoData) =
        isPressionDynamiqueRenseigneeEtInferieureA(pei, 1.0)

    /**
     * Règle par défaut pour savoir si la pression dynamique est considérée comme trop élevée
     */
    private fun isPressionDynamiqueTropEleveeDefault(pei: PeiForCalculDispoData): Boolean =
        isNaturePIBI(pei) && isPressionDynamiqueRenseigneeEtSuperieureA(pei, 16.0)

    private fun isPressionDynamiqueNullOuInferieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pressionDynamique == null || pei.pressionDynamique < seuil
    }

    private fun isPressionDynamiqueRenseigneeEtInferieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pressionDynamique != null && pei.pressionDynamique < seuil
    }

    private fun isPressionDynamiqueRenseigneeEtDansIntervalle(pei: PeiForCalculDispoData, intervalle: OpenEndRange<Double>): Boolean {
        return pei.pressionDynamique != null && pei.pressionDynamique in intervalle
    }

    private fun isPressionDynamiqueRenseigneeEtSuperieureA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pressionDynamique != null && pei.pressionDynamique > seuil
    }

    private fun isPressionDynamiqueRenseigneeEtSuperieureOuEgaleA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pressionDynamique != null && pei.pressionDynamique >= seuil
    }

    private fun isPressionDynamiqueNullOuDansIntervalle(pei: PeiForCalculDispoData, intervalle: OpenEndRange<Double>): Boolean {
        return pei.pressionDynamique == null || pei.pressionDynamique in intervalle
    }

    private fun isPressionDynamiqueNullOuInferieureOuEgaleA(pei: PeiForCalculDispoData, seuil: Double): Boolean {
        return pei.pressionDynamique == null || pei.pressionDynamique <= seuil
    }

    /**
     * Retourne TRUE si pour le PEI, la pression est renseignée et comprise entre 1 et 8 (inclus),
     * et la pression dynamique est soit nulle, soit inférieure à 1 (règle spécifique SDIS 61)
     */
    private fun isConditionPressionSdis61(pei: PeiForCalculDispoData): Boolean =
        isPressionRenseigneeEtDansIntervalle(pei, 1.0..8.0) &&
            isPressionDynamiqueNullOuInferieureA(pei, 1.0)

    /**
     * Règle par défaut pour savoir si le débit est considéré comme insuffisant
     */
    private fun isDebitInsuffisantDefault(pei: PeiForCalculDispoData): Boolean {
        if (listOf(GlobalConstants.DIAMETRE_70, GlobalConstants.DIAMETRE_80, GlobalConstants.DIAMETRE_100).contains(ensureDiametre(pei).diametreCode)) {
            return isDebitRenseigneEtDansIntervalle(pei, 0..29)
        }

        return false
    }

    /**
     * Règle par défaut pour savoir si le débit est considéré comme non conforme
     */
    private fun isDebitNonConformeDefault(pei: PeiForCalculDispoData): Boolean {
        if (isDiametre100(pei)) {
            return isDebitRenseigneEtDansIntervalle(pei, 30..59)
        }
        if (isDiametre150(pei)) {
            return isDebitRenseigneEtDansIntervalle(pei, 60..119)
        }

        return false
    }

    /**
     * Règle par défaut pour savoir si le débit est considéré comme trop élevé
     */
    private fun isDebitTropEleveDefault(pei: PeiForCalculDispoData): Boolean {
        if (listOf(GlobalConstants.DIAMETRE_70, GlobalConstants.DIAMETRE_80).contains(ensureDiametre(pei).diametreCode)) {
            return isDebitRenseigneEtSuperieurA(pei, 90)
        }
        if (isDiametre100(pei)) {
            return isDebitRenseigneEtSuperieurA(pei, 130)
        }
        if (isDiametre150(pei)) {
            return isDebitRenseigneEtSuperieurA(pei, 150)
        }

        return false
    }

    /**
     * Utilitaire retournant TRUE si les pressions statiques et dynamiques sont non nulles et comprises entre 1 et 8
     */
    private fun isPressionsBetween1And8(pei: PeiForCalculDispoData): Boolean {
        return isPressionRenseigneeEtDansIntervalle(pei, 1.0..8.0) &&
            isPressionDynamiqueRenseigneeEtSuperieureOuEgaleA(pei, 1.0) &&
            isPressionDynamiqueNullOuInferieureOuEgaleA(pei, 8.0)
    }
}
