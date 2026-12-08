import { idCodeLibelleFromEnum } from "../utils/idCodeLibelleFromEnum.tsx";

export enum TypeImpraticabilite {
  GABARIT = "Gabarit",
  TONNAGE = "Tonnage",
  ETAT_BDR = "Etat Bordure",
  MULTIPLE = "Multiple",
}

export enum TypeTravaux {
  CREATION = "Création",
  CONFORMITE = "Conformité",
  MCO = "MCO",
}

export enum TypeVoie {
  DFCI = "DFCI",
  MULTI = "Multi",
  INTERFACE = "Interface",
  PPRIF = "PPRIF",
}

export enum TypeImpasse {
  AMENAGEE = "Aménagée",
  NON_AMENAGEE = "Non aménagée",
  SANS = "Sans aménagement",
}

export enum TypeFoncier {
  DFCI = "DFCI",
  PUBLIC = "Public",
  PRIVE = "Privé",
  MIXTE = "Mixte",
  INCONNU = "Inconnu",
}

export enum TypeCroisement {
  GENERALISEE = "Généralisée",
  PONCTUELLE = "Ponctuelle",
  SANS = "Sans croisement",
}

export const listTypeImpraticabilite =
  idCodeLibelleFromEnum(TypeImpraticabilite);
export const listTypeTravaux = idCodeLibelleFromEnum(TypeTravaux);
export const listTypeVoie = idCodeLibelleFromEnum(TypeVoie);
export const listTypeImpasse = idCodeLibelleFromEnum(TypeImpasse);
export const listTypeFoncier = idCodeLibelleFromEnum(TypeFoncier);
export const listTypeCroisement = idCodeLibelleFromEnum(TypeCroisement);

export type DfciPisteEntity = {
  dfciPisteId: string;
  dfciPisteAdresse: string | null;
  dfciPisteAnneeProgramme: number | null;
  dfciPisteAnneeTravaux: number | null;
  dfciPisteCirculation: boolean | null;
  dfciPisteDateGps: Date | null;
  dfciPisteLibelle: string;
  dfciPisteNumero: string;
  dfciPisteOuverture: boolean | null;
  dfciPistePraticabilite: boolean | null;
  dfciPisteEstDfci: boolean;
  dfciPisteRetournement: boolean | null;
  dfciPisteNumTroncon: number | null;
  dfciPisteNumObjectif: string | null;
  dfciPisteLibelleObjectif: string | null;
  dfciPisteGeometrie: string;
  dfciPisteRemarque: string | null;
  dfciPisteImpraticabilite: TypeImpraticabilite | null;
  dfciPisteTravaux: TypeTravaux | null;
  dfciPisteVoie: TypeVoie;
  dfciPisteImpasse: TypeImpasse | null;
  dfciPisteFoncier: TypeFoncier | null;
  dfciPisteCroisement: TypeCroisement | null;
  dfciPisteProgramme: string | null;
  dfciPisteDfciCategoriePisteId: string;
  dfciPisteDfciMassifId: string | null;
  dfciPisteDfciPrestataireId: string | null;
  dfciPisteDfciOuvrageId: string | null;
  dfciPisteCode: string;
  dfciPisteVersion: number;
};
