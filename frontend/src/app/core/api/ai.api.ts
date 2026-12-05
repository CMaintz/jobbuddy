import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DocumentTheme, StructuredDocument } from '../models/structured-document.model';
import { Profile } from '../models/user.model';
import { GeneratedDocument } from '../models/generated-document.model';
import { CvLayoutSpec, ResumeStyle } from '../models/resume-design.model';

export interface StructuredCvGenerateRequest {
  jobId?: string;
  jobDescription?: string;
  customInstructions?: string;
  targetLanguage?: string;
  templateId?: string;
  promptTemplateId?: string;
  showProfileImage?: boolean;
  theme?: DocumentTheme;
  /** SHORT | STANDARD | DETAILED — controls the CV's page/bullet budget. */
  lengthPreference?: string;
}

export interface GenerateDocumentRequest {
  jobId?: string;
  jobDescription?: string;
  documentType: string;
  templateId?: string;
  promptTemplateId?: string;
  customInstructions?: string;
  motivationText?: string;
  recruiterContext?: string;    // recruiter reply — included as additional context
  targetLanguage?: string;
  showProfileImage?: boolean;
  theme?: DocumentTheme;
  /** SHORT | STANDARD | DETAILED — controls the letter's word/paragraph target. */
  lengthPreference?: string;
}

export interface RefineRequest {
  currentContent: string;
  userMessage: string;
  jobDescription?: string;
  targetLanguage?: string;
  /** The CV section being refined (e.g. 'profile', 'experience'); applies its section template. */
  sectionKey?: string;
  /** A template of that section's category to follow instead of the user's default for it. */
  promptTemplateId?: string;
}

export interface RefineResponse {
  refinedContent: string;
  modelUsed: string;
}

export interface ReviewRequest {
  currentContent: string;
  documentType?: string;
  jobDescription?: string;
  targetLanguage?: string;
}

export interface ReviewResponse {
  revisedContent: string;
  critique: string[];
  modelUsed: string;
}

export interface AnalysisDimensions {
  technicalSkills?: number;
  experience?: number;
  cultureFit?: number;
  careerAlignment?: number;
  /** PASS | FLAG | FAIL — unweighted veto, not part of the score. */
  location?: string;
  locationNote?: string;
}

export interface RiskSignal {
  label: string;
  /** LOW | MEDIUM | HIGH */
  severity: string;
  note?: string;
}

export interface RiskAssessment {
  /** HIGH_CONFIDENCE | CAUTION | SUSPICIOUS | NOT_ASSESSED */
  legitimacy?: string;
  legitimacyNote?: string;
  signals?: RiskSignal[];
  /** HIGH | MEDIUM | LOW | UNKNOWN */
  compensationReliability?: string;
  compensationNote?: string;
}

export interface AnalysisResponse {
  suggestions: string[];
  score: number;
  rawResponse: string;
  summary?: string;
  strengths?: string[];
  gaps?: string[];
  /** Present only for job-targeted analyses. */
  dimensions?: AnalysisDimensions;
  /** Posting/employer risk — separate from the score; job-targeted analyses only. */
  risk?: RiskAssessment;
}

export interface AnalyzeRequest {
  cvVersionId?: string;
  jobId?: string;
  jobDescription?: string;
}

export interface SkillGap {
  skill: string;
  /** Roughly how many analyzed postings ask for it. */
  demand: number;
  priority: 'HIGH' | 'MEDIUM' | 'LOW' | string;
  why?: string;
  resources?: string[];
}

export interface AiUsageTotals {
  tokensIn: number;
  tokensOut: number;
  requests: number;
}

export interface AiOperationUsage {
  operation: string;
  tokensIn: number;
  tokensOut: number;
  requests: number;
}

/**
 * What generation has cost. A provider on a flat fee reports no tokens, so zero
 * tokens against a non-zero request count means "not metered", not "nothing ran".
 */
export interface AiUsageSummary {
  allTime: AiUsageTotals;
  today: AiUsageTotals;
  byOperation: AiOperationUsage[];
}

/** What the settings screen may know about a stored key — never the key itself. */
export interface AiCredentialStatus {
  configured: boolean;
  provider: 'OPENAI' | 'GEMINI' | null;
  hint: string | null;
  model: string | null;
  updatedAt: string | null;
  /** False when the deployment has no encryption secret and so cannot store keys. */
  storageAvailable: boolean;
}

export interface SkillGapReport {
  gaps: SkillGap[];
  summary?: string;
  jobsAnalyzed: number;
}

@Injectable({ providedIn: 'root' })
export class AiApiService {
  private http = inject(HttpClient);

  getCredentialStatus(): Observable<AiCredentialStatus> {
    return this.http.get<AiCredentialStatus>('/api/v1/ai/credentials');
  }

  setCredential(provider: string, apiKey: string, model?: string): Observable<AiCredentialStatus> {
    return this.http.put<AiCredentialStatus>('/api/v1/ai/credentials', { provider, apiKey, model });
  }

  clearCredential(): Observable<void> {
    return this.http.delete<void>('/api/v1/ai/credentials');
  }

  getUsage(): Observable<AiUsageSummary> {
    return this.http.get<AiUsageSummary>('/api/v1/ai/usage');
  }

  getCvRenderModel(templateId?: string): Observable<StructuredDocument> {
    const params: Record<string, string> = {};
    if (templateId) params['templateId'] = templateId;
    return this.http.get<StructuredDocument>('/api/v1/ai/cv/render-model', { params });
  }

  generateDocument(req: GenerateDocumentRequest): Observable<StructuredDocument> {
    return this.http.post<StructuredDocument>('/api/v1/ai/generate-document', req);
  }

  generateStructuredCv(req: StructuredCvGenerateRequest): Observable<StructuredDocument> {
    return this.http.post<StructuredDocument>('/api/v1/ai/cv/generate-structured', req);
  }

  saveStructuredDocument(document: StructuredDocument, jobId?: string): Observable<StructuredDocument> {
    return this.http.post<StructuredDocument>('/api/v1/ai/documents/structured', { document, jobId });
  }

  /** Runs the letter gate again on a saved letter; answers the letter with its new verdict. */
  recheckLetter(generatedDocumentId: string): Observable<StructuredDocument> {
    return this.http.post<StructuredDocument>(`/api/v1/ai/documents/${generatedDocumentId}/letter-gate`, {});
  }

  refine(req: RefineRequest): Observable<RefineResponse> {
    return this.http.post<RefineResponse>('/api/v1/ai/refine', req);
  }

  /**
   * A design change asked for in words, as a style patch the server has checked against the
   * builder's controls. Fails with 422 code STYLE_EMPTY when no setting covers the request.
   */
  proposeResumeStyle(request: string, current: ResumeStyle): Observable<ResumeStyle> {
    return this.http.post<ResumeStyle>('/api/v1/ai/resume-style', { request, current });
  }

  /**
   * A CV layout described in words, or a change to `current`, as a whole spec the server has
   * validated. Fails with 422 code LAYOUT_EMPTY when no layout key covers the request and
   * LAYOUT_INVALID when the model's reply stayed outside the vocabulary.
   */
  buildCvLayout(request: string, current: CvLayoutSpec | null): Observable<CvLayoutSpec> {
    return this.http.post<CvLayoutSpec>('/api/v1/ai/cv-layout', { request, current });
  }

  /** Fresh-context reviewer pass: critiques the draft against the posting and revises it. */
  review(req: ReviewRequest): Observable<ReviewResponse> {
    return this.http.post<ReviewResponse>('/api/v1/ai/review', req);
  }

  analyzeCv(cvVersionId: string, jobId?: string): Observable<AnalysisResponse> {
    return this.http.post<AnalysisResponse>('/api/v1/ai/analyze', { cvVersionId, jobId });
  }

  /** Analyzes the master profile (no cvVersionId) against an optional job. */
  analyze(req: AnalyzeRequest): Observable<AnalysisResponse> {
    return this.http.post<AnalysisResponse>('/api/v1/ai/analyze', req);
  }

  /** Skill-gap heatmap across the pipeline + embedding-matched market jobs. */
  analyzeSkillGaps(): Observable<SkillGapReport> {
    return this.http.post<SkillGapReport>('/api/v1/ai/skill-gaps', {});
  }

  getDocuments(): Observable<GeneratedDocument[]> {
    return this.http.get<GeneratedDocument[]>('/api/v1/ai/documents');
  }

  parseCv(rawCvText: string): Observable<Profile> {
    return this.http.post<Profile>('/api/v1/ai/parse-cv', { rawCvText });
  }
}
