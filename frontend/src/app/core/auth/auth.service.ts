import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { BehaviorSubject, Observable, firstValueFrom, from, switchMap, throwError } from 'rxjs';
import { tap } from 'rxjs/operators';
import { User } from '../models/user.model';
import { environment } from '../../../environments/environment';
import { auth } from '../firebase/firebase.config';
import { OAuthState } from './oauth-state';
import { requiresEmailVerification } from './email-verification';
import { DESKTOP_BACKEND_ORIGIN } from '../desktop/desktop-shell';
import {
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  sendEmailVerification,
  sendPasswordResetEmail,
  signInWithPopup,
  signInWithCustomToken,
  signOut,
  onAuthStateChanged,
  reload,
  GoogleAuthProvider
} from 'firebase/auth';

/** Error code `login()` fails with when the account still has an unverified email. */
export const EMAIL_NOT_VERIFIED = 'auth/email-not-verified';

const LINKEDIN_CALLBACK_PATH = '/auth/linkedin/callback';

function linkedInAuthorizeUrl(redirectUri: string, state: string): string {
  const params = new URLSearchParams({
    response_type: 'code',
    client_id: environment.linkedInClientId,
    redirect_uri: redirectUri,
    scope: 'openid profile email',
    state
  });
  return `https://www.linkedin.com/oauth/v2/authorization?${params}`;
}

export interface MeResponse {
  userId: string;
  email: string;
  role: 'USER' | 'ADMIN';
  onboardingComplete: boolean;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  private readonly USER_KEY = 'aa_user';
  private readonly linkedInState = new OAuthState('linkedin_state');
  private readonly linkedInLinkState = new OAuthState('linkedin_link_state');
  private readonly desktop = inject(DESKTOP_BACKEND_ORIGIN) !== null;
  private currentUserLoad: Promise<MeResponse> | null = null;

  private currentUserSubject = new BehaviorSubject<User | null>(this.loadUser());
  currentUser$ = this.currentUserSubject.asObservable();

  private readonly firebaseSignedIn = signal(this.desktop || !!auth.currentUser);
  /**
   * isAuthenticated() as a signal for templates. isAuthenticated() reads the SDK directly, which
   * an OnPush view cannot see change, notably when a persisted session is restored after page
   * load. Always true in the desktop app, which has no Firebase session.
   */
  readonly signedIn = this.firebaseSignedIn.asReadonly();

  constructor() {
    onAuthStateChanged(auth, user => this.firebaseSignedIn.set(this.desktop || !!user));
  }

  /**
   * Email/password sign-in. Returns internal user record from /me, or fails with
   * `{ code: EMAIL_NOT_VERIFIED }` while the address is unverified (the backend would reject /me).
   * The Firebase session is kept in that case so the verify-email screen can resend the link.
   */
  login(email: string, password: string): Observable<MeResponse> {
    return from(signInWithEmailAndPassword(auth, email, password)).pipe(
      switchMap(cred => cred.user.emailVerified
        ? this.fetchMe()
        : throwError(() => ({ code: EMAIL_NOT_VERIFIED })))
    );
  }

  /**
   * Creates a new Firebase account and sends a verification email.
   * Does NOT sign the user in — they must click the link in their inbox first.
   */
  register(email: string, password: string): Promise<void> {
    return createUserWithEmailAndPassword(auth, email, password)
      .then(cred => sendEmailVerification(cred.user))
      .then(() => signOut(auth));
  }

  /** Google Sign-In via popup. */
  loginWithGoogle(): Observable<MeResponse> {
    return from(signInWithPopup(auth, new GoogleAuthProvider())).pipe(
      switchMap(() => this.fetchMe())
    );
  }

  /**
   * LinkedIn OAuth callback: backend exchanges the code and returns a Firebase
   * custom token; we use that to establish a real Firebase session.
   */
  linkedinCallback(code: string, redirectUri: string): Observable<MeResponse> {
    return this.http
      .post<{ customToken: string }>('/api/v1/auth/linkedin', { code, redirectUri })
      .pipe(
        switchMap(res => from(signInWithCustomToken(auth, res.customToken))),
        switchMap(() => this.fetchMe())
      );
  }

  /** Sign-in and linking share one callback, the only redirect URI registered with LinkedIn. */
  linkedInRedirectUri(): string {
    return window.location.origin + LINKEDIN_CALLBACK_PATH;
  }

  buildLinkedInAuthUrl(redirectUri: string): string {
    return linkedInAuthorizeUrl(redirectUri, this.linkedInState.issue());
  }

  /**
   * The authorize URL for linking LinkedIn to the signed-in account. The state comes from the
   * backend, which binds it to this user; it is also kept in this tab so the callback can tell a
   * link from a sign-in.
   */
  buildLinkedInLinkUrl(redirectUri: string, backendState: string): string {
    this.linkedInLinkState.remember(backendState);
    return linkedInAuthorizeUrl(redirectUri, backendState);
  }

  /** Checks the `state` LinkedIn echoed back against the one this tab issued (CSRF). One use only. */
  consumeLinkedInState(returned: string | null): boolean {
    return this.linkedInState.consume(returned);
  }

  /** True when the callback finishes a link this tab started, rather than a sign-in. One use only. */
  consumeLinkedInLinkState(returned: string | null): boolean {
    return this.linkedInLinkState.consume(returned);
  }

  logout(): Promise<void> {
    localStorage.removeItem(this.USER_KEY);
    this.currentUserSubject.next(null);
    return signOut(auth);
  }

  /** True when the signed-in Firebase user has verified their email. */
  isEmailVerified(): boolean {
    return auth.currentUser?.emailVerified ?? false;
  }

  /** Sign-in provider id of the current session: 'password', 'google.com', or custom (LinkedIn). */
  signInProvider(): string {
    return auth.currentUser?.providerData[0]?.providerId ?? 'password';
  }

  /** Email of the signed-in Firebase user, if any. */
  currentEmail(): string | null {
    return auth.currentUser?.email ?? null;
  }

  /** True when a signed-in user still has to verify their email before using the app. */
  needsEmailVerification(): boolean {
    return requiresEmailVerification(auth.currentUser);
  }

  /**
   * Re-reads the user from Firebase after they clicked the verification link. When verified it
   * also force-refreshes the ID token: the cached one still says unverified and the backend
   * would keep rejecting it until it expires.
   */
  async confirmEmailVerified(): Promise<boolean> {
    const user = auth.currentUser;
    if (!user) return false;
    await reload(user);
    if (!user.emailVerified) return false;
    await user.getIdToken(true);
    return true;
  }

  /** Loads the internal user record once the session is fully usable. */
  loadCurrentUser(): Observable<MeResponse> {
    return this.fetchMe();
  }

  /**
   * The desktop app's user record, fetched once per app start: there is no sign-in step that
   * would load it, and onboarding depends on it.
   */
  ensureCurrentUser(): Promise<MeResponse> {
    this.currentUserLoad ??= firstValueFrom(this.fetchMe()).catch(error => {
      this.currentUserLoad = null;
      throw error;
    });
    return this.currentUserLoad;
  }

  resendVerification(): Promise<void> {
    if (!auth.currentUser) return Promise.reject(new Error('Not signed in'));
    return sendEmailVerification(auth.currentUser);
  }

  /**
   * Sends the Firebase password-reset email. Without an address it goes to the signed-in
   * user; the login page passes the typed address, since a locked-out user has no session.
   */
  sendPasswordReset(to?: string): Promise<void> {
    const email = to ?? auth.currentUser?.email;
    if (!email) return Promise.reject(new Error('No email on the account'));
    return sendPasswordResetEmail(auth, email);
  }

  /**
   * Resolves once Firebase has restored (or ruled out) a persisted session.
   * On a fresh page load auth.currentUser is null until the SDK finishes reading
   * IndexedDB — checking it before this resolves misreads a logged-in user as
   * logged out.
   */
  whenAuthReady(): Promise<void> {
    return auth.authStateReady();
  }

  /** Returns the current Firebase ID token (auto-refreshed by the Firebase SDK). */
  getIdToken(): Promise<string | null> {
    return auth.authStateReady()
      .then(() => auth.currentUser ? auth.currentUser.getIdToken() : null);
  }

  /** False in the desktop app: there is no account to leave, only a login page she has no login for. */
  canSignOut(): boolean {
    return !this.desktop;
  }

  /** Always true in the desktop app, where the shell signs every request in as the local user. */
  isAuthenticated(): boolean {
    return this.desktop || !!auth.currentUser;
  }

  /** From the cached /me record, so it is known synchronously on a reload. */
  isAdmin(): boolean {
    return this.currentUserSubject.value?.role === 'ADMIN';
  }

  isOnboardingComplete(): boolean {
    return this.currentUserSubject.value?.onboardingComplete ?? true;
  }

  completeOnboarding(): Observable<void> {
    return this.http.post<void>('/api/v1/auth/complete-onboarding', {}).pipe(
      tap(() => {
        const user = this.currentUserSubject.value;
        if (user) {
          const updated: User = { ...user, onboardingComplete: true };
          localStorage.setItem(this.USER_KEY, JSON.stringify(updated));
          this.currentUserSubject.next(updated);
        }
      })
    );
  }

  private fetchMe(): Observable<MeResponse> {
    return this.http.get<MeResponse>('/api/v1/auth/me').pipe(
      tap(res => {
        const user: User = {
          id: res.userId, email: res.email, role: res.role, onboardingComplete: res.onboardingComplete,
        };
        localStorage.setItem(this.USER_KEY, JSON.stringify(user));
        this.currentUserSubject.next(user);
      })
    );
  }

  private loadUser(): User | null {
    const raw = localStorage.getItem(this.USER_KEY);
    return raw ? JSON.parse(raw) : null;
  }
}
