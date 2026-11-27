import { idCodeLibelleFromEnum } from "../utils/idCodeLibelleFromEnum.tsx";

/**
 * Enumération des différents type possible d'une aire
 */
export enum TypeAire {
  CROISEMENT = "Croisement",
  RETOURNEMENT = "Retournement",
}

export enum TypeAmenagement {
  AMENAGEE = "Aménagée",
  NATURELLE = "Naturelle",
}

export const listTypeAire = idCodeLibelleFromEnum(TypeAire);
export const listTypeAmenagement = idCodeLibelleFromEnum(TypeAmenagement);

/**
 * Type représentant les données d'une aire
 */
export type DfciAireEntity = {
  dfciAireId: string;
  dfciAireAmenagement: TypeAmenagement | null;
  dfciAireDateGps: Date | null;
  dfciAireGrandeDimension: number;
  dfciAirePetiteDimension: number;
  dfciAireType: TypeAire;
  dfciAireGeometrie: string;
  dfciAireDfciPisteId?: string | null;
  dfciAireRemarque: string | null;
  dfciAireCode: string;
  dfciAireVersion: number;
};
