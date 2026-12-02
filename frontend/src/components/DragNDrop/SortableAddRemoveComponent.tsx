import { DndContext, DragEndEvent } from "@dnd-kit/core";
import { arrayMove, SortableContext } from "@dnd-kit/sortable";
import { getIn, useFormikContext } from "formik";
import { ReactNode } from "react";
import AddRemoveComponent from "../AddRemoveComponent/AddRemoveComponent.tsx";

type SortableItem = {
  id?: string | number;
};

type SortableAddRemoveComponentType<T extends SortableItem> = {
  setData: React.Dispatch<React.SetStateAction<T[]>>;
  nomListe: string;
  defaultElement: Partial<T>;
  typeModule: string | null;
  createComponentToRepeat: (
    index: number,
    listeElements: T[],
    typeModule: string | null,
  ) => ReactNode;
  buttonLibelle?: string;
};

const SortableAddRemoveComponent = <T extends SortableItem>({
  nomListe,
  setData,
  defaultElement,
  buttonLibelle,
  createComponentToRepeat,
  typeModule,
}: SortableAddRemoveComponentType<T>) => {
  const { values } = useFormikContext<Record<string, unknown>>();
  const liste = (getIn(values, nomListe) ?? []) as T[];
  const getItemId = (item: T, index: number) => item.id ?? `sortable-${index}`;
  const sortableItemIds = liste.map((item, index) => getItemId(item, index));

  function dragEndEvent(e: DragEndEvent) {
    const { over, active } = e;

    if (!over || !active) {
      return;
    }

    setData(
      arrayMove(
        liste,
        liste.findIndex((item, index) => getItemId(item, index) === active.id),
        liste.findIndex((item, index) => getItemId(item, index) === over.id),
      ),
    );
  }

  return (
    liste && (
      <DndContext onDragEnd={dragEndEvent}>
        <SortableContext items={sortableItemIds}>
          <AddRemoveComponent
            buttonLibelle={buttonLibelle}
            name={nomListe}
            typeModule={typeModule}
            createComponentToRepeat={createComponentToRepeat}
            listeElements={liste}
            defaultElement={{
              id: Math.random(),
              ...defaultElement,
            }}
          />
        </SortableContext>
      </DndContext>
    )
  );
};

export default SortableAddRemoveComponent;
