package remocra.db

import jakarta.inject.Inject
import org.jooq.DSLContext
import remocra.db.jooq.remocra.tables.VPeiLastMesures.Companion.V_PEI_LAST_MESURES
import remocra.db.jooq.remocra.tables.VPeiVisiteDate.Companion.V_PEI_VISITE_DATE

class MaterializedViewRepository @Inject constructor(private val dsl: DSLContext) : AbstractRepository() {

    fun refreshViewVisites() {
        // Sérialise les refresh concurrents de la même vue pour éviter les deadlocks
        // lorsque plusieurs batchs arrivent en fin de transaction en même temps.
        dsl.execute("SELECT pg_advisory_xact_lock(hashtext('remocra.v_pei_visite_date.refresh'));")
        dsl.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY ${V_PEI_VISITE_DATE.qualifiedName}")
    }
    fun refreshViewMesures() {
        dsl.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY ${V_PEI_LAST_MESURES.qualifiedName}")
    }
}
