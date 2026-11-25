-- Permet de désactiver localement le refresh automatique de v_pei_visite_date dans une transaction
-- via set_config('remocra.skip_visite_refresh', 'on', true), sans verrou global ALTER TABLE.
CREATE OR REPLACE FUNCTION remocra.refresh_v_pei_visite_date()
RETURNS TRIGGER AS $$
BEGIN
    IF current_setting('remocra.skip_visite_refresh', true) = 'on' THEN
        RETURN NULL;
    END IF;

    REFRESH MATERIALIZED VIEW CONCURRENTLY remocra.v_pei_visite_date;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;
