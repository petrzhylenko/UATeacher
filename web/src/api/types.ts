/**
 * Names the web console uses for the API's schemas. The shapes are generated from contracts/openapi (schema.d.ts,
 * D-99); only the proposal payloads, which follow the AI JSON schemas in contracts/ai, are written here.
 */
import type { Schemas } from './client';

export type DocType = Schemas['DocType'];
export type VersionStatus = Schemas['DocumentVersionStatus'];
export type ProposalStatus = Schemas['ProposalStatus'];
export type NodeType = Schemas['NodeType'];
export type Subject = Schemas['SubjectResponse'];
export type DocumentVersion = Schemas['DocumentVersionResponse'];
export type DocumentSummary = Schemas['DocumentSummaryResponse'];
export type ExtractionRun = Schemas['ExtractionRunResponse'];
export type VersionStatusView = Schemas['VersionStatusResponse'];
export type PageInfo = Schemas['PageInfoResponse'];
export type PageText = Schemas['PageTextResponse'];
export type Proposal = Schemas['ProposalResponse'];
export type Completed = Schemas['ReviewCompletedResponse'];
export type CurriculumSummary = Schemas['CurriculumResponse'];
export type CompetencyView = Schemas['CompetencyResponse'];
export type CurriculumNode = Schemas['CurriculumNodeResponse'];
export type Dependency = Schemas['CompetencyDependencyResponse'];
export type CurriculumVersion = Schemas['CurriculumVersionResponse'];
export type Material = Schemas['MaterialResponse'];
export type MaterialDetail = Schemas['MaterialDetailResponse'];
export type LessonSummary = Schemas['LessonSummaryResponse'];

// ------------------------------------------------------------ proposal payloads (contracts/ai/*.schema.json)
export interface CompetencyPayload {
  code: string;
  nodePath: string[];
  statement: string;
  grade: number;
}

/** A prerequisite link proposed between two outcomes of the same run (D-118); approved or rejected as proposed. */
export interface DependencyPayload {
  competencyProposalId: string;
  prerequisiteProposalId: string;
  strength: 'REQUIRED' | 'RECOMMENDED';
  rationale: string;
  competencyStatement: string;
  prerequisiteStatement: string;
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
