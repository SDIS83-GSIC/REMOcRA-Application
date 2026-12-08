--On doit drop les views pour mettre à jour les colonnes
DROP VIEW IF EXISTS entrepotsig.v_dfci_deb_sig, entrepotsig.v_dfci_piste_sig, entrepotsig.v_dfci_aire_sig, entrepotsig.v_dfci_panneau_sig;

-- On crée la nouvelle enum pour dfci_aire"
CREATE TYPE type_amenagement AS ENUM ('AMENAGEE', 'NATURELLE');

--On met à jour les colonnes--
ALTER TABLE remocra.dfci_deb ALTER COLUMN dfci_deb_programme SET DATA TYPE TEXT;
ALTER TABLE remocra.dfci_piste ALTER COLUMN dfci_piste_programme SET DATA TYPE TEXT;
ALTER TABLE remocra.dfci_piste ALTER COLUMN dfci_piste_num_objectif SET DATA TYPE TEXT;
-- Comme dfci_aire_amenagement était un bool, je drop la colonne pour pouvoir mettre l'énum à la place
ALTER TABLE remocra.dfci_aire DROP COLUMN dfci_aire_amenagement;
ALTER TABLE remocra.dfci_aire ADD COLUMN dfci_aire_amenagement type_amenagement;

--On supprime l'énumération type_programme comme il n'est plus utilisé
DROP TYPE remocra.type_programme;

--On met à jour les valeurs de type_travaux
ALTER TYPE remocra.type_travaux RENAME VALUE 'ENTRETENIR' TO 'MCO';
ALTER TYPE remocra.type_travaux RENAME VALUE 'CREER' TO 'CREATION';

-- On passe les colonnes nullable pour correspondre au SIG
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_croisement DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_num_troncon DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_impasse DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_circulation DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_praticabilite DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_retournement DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_ouverture DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_dfci_categorie_piste_id DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_dfci_massif_id DROP NOT NULL;
ALTER TABLE dfci_piste ALTER COLUMN dfci_piste_date_gps DROP NOT NULL;

ALTER TABLE dfci_aire ALTER COLUMN dfci_aire_date_gps DROP NOT NULL;

ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_type DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_etat DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_bzero DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_date_gps DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_position DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_equipement DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_num_piste DROP NOT NULL;
ALTER TABLE dfci_panneau ALTER COLUMN dfci_panneau_libelle_piste DROP NOT NULL;

-- On recrée les views
CREATE VIEW entrepotsig.v_dfci_aire_sig AS
SELECT
    dfci_aire_id AS v_dfci_aire_sig_id,
    dfci_aire_amenagement AS v_dfci_aire_sig_amenagement,
    dfci_aire_date_gps AS v_dfci_aire_sig_date_gps,
    dfci_aire_grande_dimension AS v_dfci_aire_sig_grande_dimension,
    dfci_aire_petite_dimension AS v_dfci_aire_sig_petite_dimension,
    dfci_aire_type AS v_dfci_aire_sig_type,
    dfci_aire_dfci_piste_id AS v_dfci_aire_sig_dfci_piste_id,
    dfci_aire_remarque AS v_dfci_aire_sig_remarque,
    dfci_aire_geometrie AS v_dfci_aire_sig_geometrie,
    dfci_aire_code AS v_dfci_aire_sig_code,
    dfci_aire_version AS v_dfci_aire_sig_version
FROM remocra.dfci_aire;

CREATE VIEW entrepotsig.v_dfci_piste_sig AS
SELECT
    dfci_piste_id AS v_dfci_piste_sig_id,
    dfci_piste_adresse AS v_dfci_piste_sig_adresse,
    dfci_piste_annee_programme AS v_dfci_piste_sig_annee_programme,
    dfci_piste_annee_travaux AS v_dfci_piste_sig_annee_travaux,
    dfci_piste_circulation AS v_dfci_piste_sig_circulation,
    dfci_piste_date_gps AS v_dfci_piste_sig_date_gps,
    dfci_piste_libelle AS v_dfci_piste_sig_libelle,
    dfci_piste_numero AS v_dfci_piste_sig_numero,
    dfci_piste_ouverture AS v_dfci_piste_sig_ouverture,
    dfci_piste_est_dfci AS v_dfci_piste_sig_est_dfci,
    dfci_piste_retournement AS v_dfci_piste_sig_retournement,
    dfci_piste_num_troncon AS v_dfci_piste_sig_num_troncon,
    dfci_piste_num_objectif AS v_dfci_piste_sig_num_objectif,
    dfci_piste_libelle_objectif AS v_dfci_piste_sig_libelle_objectif,
    dfci_piste_geometrie AS v_dfci_piste_sig_geometrie,
    dfci_piste_impraticabilite AS v_dfci_piste_sig_impraticabilite,
    dfci_piste_travaux AS v_dfci_piste_sig_travaux,
    dfci_piste_voie AS v_dfci_piste_sig_voie,
    dfci_piste_impasse AS v_dfci_piste_sig_impasse,
    dfci_piste_foncier AS v_dfci_piste_sig_foncier,
    dfci_piste_croisement AS v_dfci_piste_sig_croisement,
    dfci_piste_programme AS v_dfci_piste_sig_programme,
    dfci_piste_praticabilite AS v_dfci_piste_sig_praticabilite,
    dfci_piste_remarque AS v_dfci_piste_sig_remarque,
    dfci_piste_code AS v_dfci_piste_sig_code,
    dfci_piste_dfci_categorie_piste_id AS v_dfci_piste_sig_dfci_categorie_piste_id,
    dfci_piste_dfci_massif_id AS v_dfci_piste_sig_dfci_massif_id,
    dfci_piste_dfci_prestataire_id AS v_dfci_piste_sig_dfci_prestataire_id,
    dfci_piste_dfci_ouvrage_id AS v_dfci_piste_sig_dfci_ouvrage_id,
    dfci_piste_version AS v_dfci_piste_sig_version
FROM remocra.dfci_piste;

CREATE VIEW entrepotsig.v_dfci_deb_sig AS
SELECT
    dfci_deb_id AS v_dfci_deb_sig_id,
    dfci_deb_libelle AS v_dfci_deb_sig_libelle,
    dfci_deb_annee_programme AS v_dfci_deb_sig_annee_programme,
    dfci_deb_annee_travaux AS v_dfci_deb_sig_annee_travaux,
    dfci_deb_mois_travaux AS v_dfci_deb_sig_mois_travaux,
    dfci_deb_annee_edition AS v_dfci_deb_sig_annee_edition,
    dfci_deb_largeur AS v_dfci_deb_sig_largeur,
    dfci_deb_surface AS v_dfci_deb_sig_surface,
    dfci_deb_geometrie AS v_dfci_deb_sig_geometrie,
    dfci_deb_type AS v_dfci_deb_sig_type,
    dfci_deb_programme AS v_dfci_deb_sig_programme,
    dfci_deb_travaux AS v_dfci_deb_sig_travaux,
    dfci_deb_remarque AS v_dfci_deb_sig_remarque,
    dfci_deb_code AS v_dfci_deb_sig_code,
    dfci_deb_dfci_massif_id AS v_dfci_deb_sig_dfci_massif_id,
    dfci_deb_dfci_prestataire_id AS v_dfci_deb_sig_dfci_prestataire_id,
    dfci_deb_dfci_ouvrage_id AS v_dfci_deb_sig_dfci_ouvrage_id,
    dfci_deb_version AS v_dfci_deb_sig_version
FROM remocra.dfci_deb;

CREATE VIEW entrepotsig.v_dfci_panneau_sig AS
SELECT
    dfci_panneau_id AS v_dfci_panneau_sig_id,
    dfci_panneau_type AS v_dfci_panneau_sig_type,
    dfci_panneau_etat AS v_dfci_panneau_sig_etat,
    dfci_panneau_bzero AS v_dfci_panneau_sig_bzero,
    dfci_panneau_date_gps AS v_dfci_panneau_sig_date_gps,
    dfci_panneau_position AS v_dfci_panneau_sig_position,
    dfci_panneau_equipement AS v_dfci_panneau_sig_equipement,
    dfci_panneau_dfci_piste_id AS v_dfci_panneau_sig_dfci_piste_id,
    dfci_panneau_num_piste AS v_dfci_panneau_sig_num_piste,
    dfci_panneau_libelle_piste AS v_dfci_panneau_sig_libelle_piste,
    dfci_panneau_remarque AS v_dfci_panneau_sig_remarque,
    dfci_panneau_geometrie AS v_dfci_panneau_sig_geometrie,
    dfci_panneau_code AS v_dfci_panneau_sig_code,
    dfci_panneau_version AS v_dfci_panneau_sig_version
FROM remocra.dfci_panneau;
