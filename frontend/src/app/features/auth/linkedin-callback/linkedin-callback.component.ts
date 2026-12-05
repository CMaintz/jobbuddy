import { ChangeDetectorRef, Component, OnInit, inject, ChangeDetectionStrategy } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslateModule } from '@ngx-translate/core';
import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { AuthService } from '../../../core/auth/auth.service';
import { LinkedInLinkApiService } from '../../../core/api/linkedin-link.api';

/** Error code the backend sends when another account already holds the LinkedIn email. */
const ACCOUNT_EXISTS = 'ACCOUNT_EXISTS';

/** Link refusals the user can act on, by the code the backend sends. */
const LINK_REFUSALS: Record<string, string> = {
  LINKEDIN_LINKED_ELSEWHERE: 'settings.linkedIn.error.linkedElsewhere',
  LINKEDIN_ANOTHER_ALREADY_LINKED: 'settings.linkedIn.error.anotherLinked',
};

/**
 * Only refusals the user can act on get their own message. Any other failure, including a 409
 * from a sign-in collision, is worth simply retrying.
 */
function callbackErrorKey(e: HttpErrorResponse): string {
  if (e?.status === HttpStatusCode.Forbidden) return 'auth.error.linkedInEmailUnverified';
  if (e?.status === HttpStatusCode.Conflict && e.error?.code === ACCOUNT_EXISTS) {
    return 'auth.error.linkedInAccountExists';
  }
  return 'auth.error.linkedInFailed';
}

/** A 403 here means the backend refused the link state: it expired, or was used already. */
function linkErrorKey(e: HttpErrorResponse): string {
  if (e?.status === HttpStatusCode.Forbidden) return 'settings.linkedIn.error.expired';
  return LINK_REFUSALS[e?.error?.code] ?? 'settings.linkedIn.error.failed';
}

/**
 * LinkedIn returns here both from sign-in and from linking LinkedIn in settings, since only one
 * redirect URI is registered. The state this tab stored tells the two apart.
 */
@Component({
  selector: 'app-linkedin-callback',
  imports: [RouterLink, TranslateModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './linkedin-callback.component.html'
})
export class LinkedInCallbackComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private authService = inject(AuthService);
  private linkApi = inject(LinkedInLinkApiService);
  private cdr = inject(ChangeDetectorRef);

  error = '';
  linking = false;

  ngOnInit(): void {
    const params = this.route.snapshot.queryParamMap;
    const state = params.get('state');
    const code = params.get('code');
    if (state && this.authService.consumeLinkedInLinkState(state)) {
      this.linking = true;
      this.completeLink(code, state);
      return;
    }
    if (!this.authService.consumeLinkedInState(state)) {
      this.error = 'auth.error.linkedInState';
      return;
    }
    if (!code) {
      this.error = 'auth.error.linkedInNoCode';
      return;
    }
    this.authService.linkedinCallback(code, this.authService.linkedInRedirectUri()).subscribe({
      next: (res) => this.router.navigate([res.onboardingComplete ? '/dashboard' : '/onboarding']),
      error: (e: HttpErrorResponse) => this.fail(callbackErrorKey(e))
    });
  }

  /** No code means the user cancelled at LinkedIn or LinkedIn refused; either way, try again. */
  private completeLink(code: string | null, state: string): void {
    if (!code) {
      this.error = 'settings.linkedIn.error.failed';
      return;
    }
    this.linkApi.complete(code, this.authService.linkedInRedirectUri(), state).subscribe({
      next: () => this.router.navigate(['/settings'], { queryParams: { section: 'account' } }),
      error: (e: HttpErrorResponse) => this.fail(linkErrorKey(e))
    });
  }

  private fail(key: string): void {
    this.error = key;
    this.cdr.markForCheck();
  }
}
