package remocra.usecase.utilisateur

import jakarta.inject.Inject
import org.jooq.exception.NoDataFoundException
import remocra.auth.AuthModule
import remocra.auth.WrappedUserInfo
import remocra.data.UtilisateurData
import remocra.data.enums.ErrorType
import remocra.db.OrganismeRepository
import remocra.db.UtilisateurRepository
import remocra.db.jooq.historique.enums.TypeObjet
import remocra.db.jooq.historique.enums.TypeOperation
import remocra.db.jooq.remocra.enums.Droit
import remocra.eventbus.tracabilite.TracabiliteEvent
import remocra.exception.RemocraResponseException
import remocra.keycloak.KeycloakApi
import remocra.keycloak.KeycloakToken
import remocra.usecase.AbstractCUDUseCase

class DeleteUtilisateurUseCase
@Inject
constructor(
    private val keycloakToken: KeycloakToken,
    private val keycloakClient: AuthModule.KeycloakClient,
    private val keycloakApi: KeycloakApi,
    private val utilisateurRepository: UtilisateurRepository,
    private val organismeRepository: OrganismeRepository,
) :
    AbstractCUDUseCase<UtilisateurData>(TypeOperation.DELETE) {

    override fun checkDroits(userInfo: WrappedUserInfo) {
        if (!userInfo.hasDroit(droitWeb = Droit.ADMIN_UTILISATEURS_A) &&
            !userInfo.hasDroit(droitWeb = Droit.ADMIN_UTILISATEURS_ORGA_A)
        ) {
            throw RemocraResponseException(ErrorType.UTILISATEUR_FORBIDDEN)
        }
    }

    override fun postEvent(element: UtilisateurData, userInfo: WrappedUserInfo) {
        eventBus.post(
            TracabiliteEvent(
                pojo = element,
                pojoId = element.utilisateurId,
                typeOperation = typeOperation,
                typeObjet = TypeObjet.UTILISATEUR,
                auteurTracabilite = userInfo.getInfosTracabilite(),
                date = dateUtils.now(),
            ),
        )
    }

    override fun execute(userInfo: WrappedUserInfo, element: UtilisateurData): UtilisateurData {
        val tokenResponse = keycloakToken.getToken(keycloakClient.clientId, keycloakClient.clientSecret).execute().body()!!

        try {
            val token = "${tokenResponse.tokenType} ${tokenResponse.accessToken}"

            val keycloakId = utilisateurRepository.getKeycloakId(element.utilisateurId)

            // On supprime dans keycloak
            val deleteResponse = keycloakApi.deleteUser(token, keycloakId)
                .execute()

            if (!deleteResponse.isSuccessful) {
                throw RemocraResponseException(ErrorType.UTILISATEUR_SUPPRESSION_KEYCLOAK)
            }

            utilisateurRepository.removeUtilisateurFromJobs(element.utilisateurId)

            when (utilisateurRepository.deleteUtilisateur(element.utilisateurId)) {
                1 -> Result.Success()
                0 -> throw NoDataFoundException("L'utilisateur n'existe pas")
                else -> throw RuntimeException("Erreur lors de la suppression de l'utilisateur")
            }
            return element
        } finally {
            keycloakToken.revokeToken(tokenResponse.accessToken, keycloakClient.clientId, keycloakClient.clientSecret).execute()
        }
    }

    override fun checkContraintes(userInfo: WrappedUserInfo, element: UtilisateurData) {
        // Si l'utilisateur a réservé une tournée, on interdit la suppression
        if (utilisateurRepository.checkExistsInTournee(element.utilisateurId)) {
            throw RemocraResponseException(ErrorType.UTILISATEUR_TOURNEE_RESERVEE)
        }

        if (!userInfo.hasDroit(droitWeb = Droit.ADMIN_UTILISATEURS_A) && (!userInfo.isSuperAdmin)) {
            userInfo.affiliatedOrganismeIds?.contains(element.utilisateurOrganismeId)?.let {
                if (!it) {
                    throw RemocraResponseException(ErrorType.UTILISATEUR_FORBIDDEN)
                }
            }
        }
    }
}
