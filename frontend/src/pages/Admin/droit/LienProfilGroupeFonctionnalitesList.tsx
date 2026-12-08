import { useFormikContext } from "formik";
import { Form, Table } from "react-bootstrap";
import { object } from "yup";
import Loading from "../../../components/Elements/Loading/Loading.tsx";
import PageTitle from "../../../components/Elements/PageTitle/PageTitle.tsx";
import { useGet } from "../../../components/Fetch/useFetch.tsx";
import { FormContainer } from "../../../components/Form/Form.tsx";
import MyFormik from "../../../components/Form/MyFormik.tsx";
import SubmitFormButtons from "../../../components/Form/SubmitFormButtons.tsx";
import { IconInfo, IconUtilisateurs } from "../../../components/Icon/Icon.tsx";
import TooltipCustom from "../../../components/Tooltip/Tooltip.tsx";
import {
  SECTION_DROIT,
  TypeDroitInfobulle,
  TypeDroitLabel,
  TypeDroitSection,
} from "../../../enums/DroitEnum.tsx";
import url from "../../../module/fetch.tsx";

const LienProfilGroupeFonctionnalitesList = () => {
  const lienGroupeFonctionnalitesListState = useGet(
    url`/api/lien-groupe-fonctionnalites`,
  );

  if (!lienGroupeFonctionnalitesListState.isResolved) {
    return <Loading />;
  }

  const { groupeFonctionnalitesList, typeDroitList } =
    lienGroupeFonctionnalitesListState.data;

  return (
    <MyFormik
      initialValues={groupeFonctionnalitesList}
      validationSchema={object()}
      isPost={false}
      submitUrl={`/api/lien-groupe-fonctionnalites/update`}
      onSubmit={() => lienGroupeFonctionnalitesListState.reload()}
      fluid={true}
    >
      <LienProfilInner typeDroitList={typeDroitList} />
    </MyFormik>
  );
};

const LienProfilInner = ({ typeDroitList }: { typeDroitList: any[] }) => {
  const { values, setFieldValue, resetForm } = useFormikContext();
  return (
    <>
      <PageTitle
        title={
          <>
            Attribution des fonctionnalités
            <TooltipCustom
              tooltipText={
                "Cet écran permet d'attribuer ou non les différents droits ci-dessous aux groupes de fonctionnalités définis en amont. Pour chaque groupe, cochez les droits que vous voulez lui attribuer. Certains droits sont liés entre eux, par exemple si vous cochez le droit d'administration, les droit d'accès CRUD associés seront automatiquement cochés."
              }
              tooltipId={"tooltip-groupe-fonctionnalites"}
            >
              <IconInfo />
            </TooltipCustom>
          </>
        }
        icon={<IconUtilisateurs />}
      />
      <FormContainer>
        <Parent>
          <Table striped bordered hover>
            <thead>
              <tr>
                <th
                  className={"sticky-col-1"}
                  style={{
                    "min-width": "300px",
                    "border-right": "1px solid #dee2e6",
                  }}
                >
                  Libellé
                </th>
                {values.map((groupeFonctionnalites, idxPD) => (
                  <th key={idxPD}>
                    {TypeDroitLabel.get(
                      groupeFonctionnalites.groupeFonctionnalitesLibelle,
                    )
                      ? TypeDroitLabel.get(
                          groupeFonctionnalites.groupeFonctionnalitesLibelle,
                        )
                      : groupeFonctionnalites.groupeFonctionnalitesLibelle}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {Object.values(SECTION_DROIT).map((currentSection) => {
                return (
                  <>
                    <tr>
                      <td
                        colSpan={1 + values.length}
                        className={
                          "bg-primary text-light text-center fw-bolder"
                        }
                        style={{
                          "border-right": "1px solid #dee2e6",
                        }}
                      >
                        <div className="section-header-cell">
                          {currentSection}
                        </div>
                      </td>
                    </tr>
                    {TypeDroitSection.entries()
                      .filter(([, value]) => value === currentSection)
                      .map(([key]) => {
                        return (
                          <>
                            {typeDroitList
                              .filter((typeDroit) => key === typeDroit)
                              .map((typeDroit, idxTD) => {
                                return (
                                  <tr key={idxTD}>
                                    <td className={"sticky-col-1"}>
                                      <TooltipCustom
                                        maxWidth={300}
                                        tooltipId={`tooltip-${idxTD}`}
                                        tooltipText={typeDroit}
                                        nowrap={false}
                                      >
                                        <>
                                          {TypeDroitLabel.get(typeDroit)
                                            ? TypeDroitLabel.get(typeDroit)
                                            : ""}{" "}
                                        </>
                                      </TooltipCustom>
                                      {TypeDroitInfobulle.get(typeDroit) && (
                                        <TooltipCustom
                                          tooltipId={`infobulle-${idxTD}`}
                                          tooltipText={TypeDroitInfobulle.get(
                                            typeDroit,
                                          )}
                                          nowrap={false}
                                        >
                                          <span className="ps-1">
                                            <IconInfo />
                                          </span>
                                        </TooltipCustom>
                                      )}
                                    </td>
                                    {values.map(
                                      (groupeFonctionnalites, idxPD) => (
                                        <td
                                          key={`${idxTD}${idxPD}`}
                                          className={"text-center"}
                                        >
                                          <Form.Check
                                            type={"checkbox"}
                                            id={`check-${idxTD}-${idxPD}`}
                                          >
                                            <Form.Check.Input
                                              type={"checkbox"}
                                              value={typeDroit}
                                              checked={groupeFonctionnalites.groupeFonctionnalitesDroits?.some(
                                                (e) => e === typeDroit,
                                              )}
                                              onChange={(event) => {
                                                const value =
                                                  event.currentTarget.value;
                                                const arrayVal = [value];
                                                const right = value.substring(
                                                  value.lastIndexOf("_") + 1,
                                                );
                                                const left = value.substring(
                                                  0,
                                                  value.lastIndexOf("_"),
                                                );
                                                const droitsActuels =
                                                  values[idxPD]
                                                    .groupeFonctionnalitesDroits;
                                                if (
                                                  event.currentTarget.checked
                                                ) {
                                                  if (
                                                    ((value === "ATLAS_C" &&
                                                      droitsActuels.includes(
                                                        "ATLAS_D",
                                                      )) ||
                                                      (value === "ATLAS_D" &&
                                                        droitsActuels.includes(
                                                          "ATLAS_C",
                                                        ))) &&
                                                    !droitsActuels.includes(
                                                      "ATLAS_A",
                                                    )
                                                  ) {
                                                    arrayVal.push("ATLAS_A");
                                                  }
                                                  // si un droit _A est coché, on rajoute les droits équivalents
                                                  if (
                                                    right === "A" &&
                                                    value !==
                                                      "ADMIN_UTILISATEURS_A" &&
                                                    value !== "GEST_SITE_A"
                                                  ) {
                                                    typeDroitList.forEach(
                                                      (typeDroit) => {
                                                        const substr =
                                                          typeDroit.substring(
                                                            0,
                                                            value.lastIndexOf(
                                                              "_",
                                                            ),
                                                          );
                                                        if (
                                                          left === substr &&
                                                          values[
                                                            idxPD
                                                          ].groupeFonctionnalitesDroits.indexOf(
                                                            typeDroit,
                                                          ) === -1
                                                        ) {
                                                          arrayVal.push(
                                                            typeDroit,
                                                          );
                                                        }
                                                      },
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ORGANISME_CONTACT_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_ORGANISME_A",
                                                      "ADMIN_ORGANISME_R",
                                                    );
                                                  }
                                                  if (
                                                    value === "GEST_CONTACT_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "GEST_SITE_A",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ADMIN_UTILISATEURS_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_UTILISATEURS_R",
                                                      "ADMIN_UTILISATEURS_ORGA_A",
                                                      "ADMIN_UTILISATEURS_ORGA_R",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ADMIN_UTILISATEURS_R"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_UTILISATEURS_ORGA_R",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "IMPORT_UTILISATEUR_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_UTILISATEURS_ORGA_R",
                                                      "ADMIN_UTILISATEURS_ORGA_A",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "OLDEB_PROPRIETAIRE_C"
                                                  ) {
                                                    arrayVal.push("OLDEB_C");
                                                    arrayVal.push("OLDEB_R");
                                                  }
                                                  if (
                                                    value === "OLDEB_C" ||
                                                    value === "OLDEB_U"
                                                  ) {
                                                    arrayVal.push(
                                                      "OLDEB_PROPRIETAIRE_C",
                                                      "OLDEB_R",
                                                    );
                                                  }
                                                  setFieldValue(
                                                    `${idxPD}.groupeFonctionnalitesDroits`,
                                                    [
                                                      ...values[idxPD]
                                                        .groupeFonctionnalitesDroits,
                                                      ...arrayVal,
                                                    ],
                                                  );
                                                } else {
                                                  // Si on décoche "Administrer l'atlas", on décoche automatique éditer les documents et supprimer les documents.
                                                  if (value === "ATLAS_A") {
                                                    arrayVal.push(
                                                      "ATLAS_C",
                                                      "ATLAS_D",
                                                    );
                                                  }
                                                  if (
                                                    value === "OLDEB_U" &&
                                                    !droitsActuels.includes(
                                                      "OLDEB_C",
                                                    )
                                                  ) {
                                                    arrayVal.push(
                                                      "OLDEB_PROPRIETAIRE_C",
                                                    );
                                                  }

                                                  if (value === "OLDEB_R") {
                                                    arrayVal.push(
                                                      "OLDEB_C",
                                                      "OLDEB_D",
                                                      "OLDEB_U",
                                                      "OLDEB_PROPRIETAIRE_C",
                                                    );
                                                  }

                                                  if (
                                                    value === "OLDEB_C" &&
                                                    !droitsActuels.includes(
                                                      "OLDEB_U",
                                                    )
                                                  ) {
                                                    arrayVal.push(
                                                      "OLDEB_PROPRIETAIRE_C",
                                                    );
                                                  }

                                                  if (
                                                    value ===
                                                    "ADMIN_UTILISATEURS_ORGA_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_UTILISATEURS_A",
                                                      "IMPORT_UTILISATEUR_A",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ADMIN_UTILISATEURS_ORGA_R"
                                                  ) {
                                                    arrayVal.push(
                                                      "ADMIN_UTILISATEURS_R",
                                                      "ADMIN_UTILISATEURS_A",
                                                      "IMPORT_UTILISATEUR_A",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ADMIN_ORGANISME_R"
                                                  ) {
                                                    arrayVal.push(
                                                      "ORGANISME_CONTACT_A",
                                                    );
                                                  }
                                                  if (
                                                    value ===
                                                    "ADMIN_ORGANISME_A"
                                                  ) {
                                                    arrayVal.push(
                                                      "ORGANISME_CONTACT_A",
                                                    );
                                                  }
                                                  if (value === "TOURNEE_A") {
                                                    arrayVal.push(
                                                      "TOURNEE_ORDRE_PEIS_U",
                                                    );
                                                  }
                                                  if (value === "TOURNEE_R") {
                                                    arrayVal.push(
                                                      "TOURNEE_ORDRE_PEIS_U",
                                                      "TOURNEE_RESERVATION_D",
                                                      "TOURNEE_FORCER_POURCENTAGE_E",
                                                      "RAZ_MES_ROP_E",
                                                      "ADMIN_ROP_A",
                                                    );
                                                  }
                                                  // si un droit _CRUD est décoché, on tente de retirer le droit _A s'il existe
                                                  if (
                                                    "CRUD"
                                                      .split("")
                                                      .some(
                                                        (action) =>
                                                          action === right,
                                                      )
                                                  ) {
                                                    arrayVal.push(`${left}_A`);
                                                  }
                                                  setFieldValue(
                                                    `${idxPD}.groupeFonctionnalitesDroits`,
                                                    values[
                                                      idxPD
                                                    ].groupeFonctionnalitesDroits?.filter(
                                                      (v) =>
                                                        v &&
                                                        !arrayVal.some(
                                                          (a) => v === a,
                                                        ),
                                                    ),
                                                  );
                                                }
                                              }}
                                            />
                                          </Form.Check>
                                        </td>
                                      ),
                                    )}
                                  </tr>
                                );
                              })}
                          </>
                        );
                      })}
                  </>
                );
              })}
            </tbody>
          </Table>
        </Parent>
        <SubmitFormButtons
          onSecondaryActionClick={() => resetForm()}
          secondaryActionTitle={"Annuler"}
        />
      </FormContainer>
    </>
  );
};

const Parent = ({ children }: { children?: ReactNode }) => {
  return <div className={"container-profil"}>{children}</div>;
};

export default LienProfilGroupeFonctionnalitesList;
