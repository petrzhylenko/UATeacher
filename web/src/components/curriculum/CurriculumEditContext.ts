import { createContext, useContext } from 'react';
import type { CompetencyView, CurriculumVersion, DocumentSummary } from '../../api/types';

export interface CompetencyOption extends CompetencyView {
  subjectName: string;
}

export interface CurriculumEdit {
  version: CurriculumVersion;
  /** All competencies of the version, for dependency pickers and code lookups. */
  competencies: Map<string, CompetencyOption>;
  /** Documents the parent uploaded: sources for manually added competencies. */
  documents: DocumentSummary[];
  reload: () => Promise<void>;
}

export const CurriculumEditContext = createContext<CurriculumEdit | null>(null);

export function useCurriculumEdit(): CurriculumEdit {
  const ctx = useContext(CurriculumEditContext);
  if (!ctx) throw new Error('useCurriculumEdit outside CurriculumEditContext');
  return ctx;
}
