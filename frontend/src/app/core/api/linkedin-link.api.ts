import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';

const BASE = '/api/v1/users/me/linkedin';

/** Linking LinkedIn to the signed-in account, so it can be used to sign in. */
@Injectable({ providedIn: 'root' })
export class LinkedInLinkApiService {
  private http = inject(HttpClient);

  isLinked(): Observable<boolean> {
    return this.http.get<{ linked: boolean }>(BASE).pipe(map(r => r.linked));
  }

  /** The OAuth state the backend bound to this user, to send to LinkedIn. */
  start(): Observable<string> {
    return this.http.post<{ state: string }>(`${BASE}/link-state`, {}).pipe(map(r => r.state));
  }

  complete(code: string, redirectUri: string, state: string): Observable<void> {
    return this.http.put<void>(BASE, { code, redirectUri, state });
  }

  unlink(): Observable<void> {
    return this.http.delete<void>(BASE);
  }
}
