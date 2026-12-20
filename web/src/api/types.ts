export type DocType = 'PROGRAM' | 'TEXTBOOK' | 'WORKBOOK' | 'READER' | 'OTHER';
export type VersionStatus =
  'UPLOADED' | 'PROCESSING' | 'EXTRACTED' | 'IN_REVIEW' | 'ACTIVE' | 'SUPERSEDED' | 'FAILED';
export type ProposalStatus = 'PENDING' | 'APPROVED' | 'EDITED' | 'REJECTED' | 'APPLIED';

export interface Subject {
  id: string;
  code: string;
  nameUk: string;
}

export interface DocumentVersion {
  id: string;
  documentId: string;
  versionNo: number;
  status: VersionStatus;
  statusReason?: string;
  pageCount?: number;
  hasTextLayer?: boolean;
  ocrRequired?: boolean;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export interface DocumentSummary {
  id: string;
  docType: DocType;
  title: string;
  authors?: string;
  subjectId?: string;
  gradeFrom?: number;
  gradeTo?: number;
  latestVersion: DocumentVersion;
}

export interface ExtractionRun {
  id: string;
  kind: string;
  status: string;
  chunksTotal: number;
  chunksDone: number;
  chunksFailed: number;
  proposals: number;
  errorCode?: string;
}

export interface VersionStatusView {
  version: DocumentVersion;
  proposalCounts: Record<ProposalStatus, number>;
  runs: ExtractionRun[];
}

export interface PageInfo {
  page: number;
  source: 'TEXT_LAYER' | 'VISION' | 'NONE';
  chars: number;
}

export interface PageText {
  page: number;
  source: string;
  text: string;
}

export interface CompetencyPayload {
  code: string;
  nodePath: string[];
  statement: string;
  grade: number;
}

export interface MaterialPayloadItem {
  kind: 'THEORY' | 'EXERCISE' | 'READING_TEXT';
  label: string;
  page: number;
  summaryUk: string;
  quote: string;
  quoteVerified?: boolean;
}

export interface LessonPayload {
  title: string;
  label: string;
  firstPage: number;
  lastPage: number;
  grade?: number;
  materials: MaterialPayloadItem[];
  competencyIds: string[];
  competencyRefs: string[];
}

export interface Proposal {
  id: string;
  type: 'COMPETENCY' | 'LEARNING_MATERIAL';
  ordinal: number;
  status: ProposalStatus;
  payload: CompetencyPayload | LessonPayload;
  editedPayload?: CompetencyPayload | LessonPayload;
  sourcePage: number;
  sourceQuote: string;
  quoteVerified: boolean;
  confidence?: number;
  issues: string[];
  appliedEntityId?: string;
  version: number;
}

export interface Completed {
  documentVersionId: string;
  applied: number;
  curriculumVersionId?: string;
  materialsCreated: number;
}

export interface CurriculumSummary {
  id: string;
  name: string;
  kind: string;
  shared: boolean;
  versions: {
    id: string;
    editionLabel: string;
    status: string;
    activatedAt?: string;
    competencyCount: number;
  }[];
}

export interface CompetencyView {
  id: string;
  code: string;
  statement: string;
  grade: number;
  status: string;
  sourcePage: number;
  sourceQuote: string;
  sourceDocumentVersionId: string;
}

export interface CurriculumNode {
  id: string;
  nodeType: string;
  title: string;
  children: CurriculumNode[];
  competencies: CompetencyView[];
}

export interface CurriculumVersion {
  id: string;
  curriculumName: string;
  editionLabel: string;
  status: string;
  version: number;
  subjects: {
    id: string;
    subjectCode: string;
    subjectName: string;
    gradeFrom: number;
    gradeTo: number;
    nodes: CurriculumNode[];
  }[];
  dependencies: { id: string; competencyId: string; prerequisiteId: string; strength: string }[];
}

export interface Material {
  id: string;
  documentVersionId: string;
  grade?: number;
  kind: 'LESSON' | 'THEORY' | 'EXERCISE' | 'READING_TEXT';
  title: string;
  label?: string;
  firstPage: number;
  lastPage: number;
  summary?: string;
}

export interface MaterialDetail {
  material: Material;
  textContent: string;
  children: { material: Material; textContent: string }[];
  competencies: { id: string; code: string; statement: string; nodePath: string[] }[];
}
