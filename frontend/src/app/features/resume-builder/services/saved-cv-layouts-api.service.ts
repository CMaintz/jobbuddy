import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CvLayoutSpec } from '../../../core/models/resume-design.model';

/**
 * A CV layout she saved under a name. The backend re-validates the stored spec on every read:
 * when it no longer passes, `usable` is false and `spec` is null, so it can be renamed or
 * deleted but not picked.
 */
export interface SavedCvLayout {
  id: string;
  name: string;
  spec: CvLayoutSpec | null;
  usable: boolean;
  createdAt: string;
  updatedAt: string;
}

@Injectable({ providedIn: 'root' })
export class SavedCvLayoutsApiService {
  private http = inject(HttpClient);
  private base = '/api/v1/cv-layouts';

  list(): Observable<SavedCvLayout[]> {
    return this.http.get<SavedCvLayout[]>(this.base);
  }

  /** Refused with a 400 when the name is blank or over 80 characters, or the spec is invalid. */
  create(name: string, spec: CvLayoutSpec): Observable<SavedCvLayout> {
    return this.http.post<SavedCvLayout>(this.base, { name, spec });
  }

  rename(id: string, name: string): Observable<SavedCvLayout> {
    return this.http.patch<SavedCvLayout>(`${this.base}/${id}`, { name });
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`);
  }
}
