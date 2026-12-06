import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { TranslateModule } from '@ngx-translate/core';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { AuthService, MeResponse } from '../../../core/auth/auth.service';
import { LinkedInLinkApiService } from '../../../core/api/linkedin-link.api';
import { LinkedInCallbackComponent } from './linkedin-callback.component';
import type { Mocked } from 'vitest';
import { spyObj } from '../../../../testing/spy-obj';

describe('LinkedInCallbackComponent', () => {
  const REDIRECT_URI = 'https://app.example.com/auth/linkedin/callback';
  let authService: Mocked<AuthService>;
  let linkApi: Mocked<LinkedInLinkApiService>;
  let router: Router;

  function failure(status: number, code?: string) {
    return throwError(() => new HttpErrorResponse({ status, error: { code } }));
  }

  function run(
    query: Record<string, string>, stateMatches: boolean, failStatus?: number, failCode?: string,
    linkStateMatches = false,
  ): LinkedInCallbackComponent {
    authService = spyObj<AuthService>(
      ['linkedinCallback', 'consumeLinkedInState', 'consumeLinkedInLinkState', 'linkedInRedirectUri']);
    authService.consumeLinkedInState.mockReturnValue(stateMatches);
    authService.consumeLinkedInLinkState.mockReturnValue(linkStateMatches);
    authService.linkedInRedirectUri.mockReturnValue(REDIRECT_URI);
    authService.linkedinCallback.mockReturnValue(failStatus
      ? failure(failStatus, failCode)
      : of({ onboardingComplete: true } as MeResponse));
    linkApi = spyObj<LinkedInLinkApiService>(['complete']);
    linkApi.complete.mockReturnValue(failStatus ? failure(failStatus, failCode) : of(undefined));
    TestBed.configureTestingModule({
      imports: [LinkedInCallbackComponent, TranslateModule.forRoot()],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authService },
        { provide: LinkedInLinkApiService, useValue: linkApi },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
      ],
    });
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const component = TestBed.createComponent(LinkedInCallbackComponent).componentInstance;
    component.ngOnInit();
    return component;
  }

  it('exchanges the code when the state matches', () => {
    const component = run({ code: 'abc', state: 'issued' }, true);

    expect(authService.consumeLinkedInState).toHaveBeenCalledWith('issued');
    expect(authService.linkedinCallback).toHaveBeenCalled();
    expect(component.error).toBe('');
  });

  it('rejects a mismatched state without exchanging the code', () => {
    const component = run({ code: 'abc', state: 'forged' }, false);

    expect(authService.linkedinCallback).not.toHaveBeenCalled();
    expect(component.error).toBe('auth.error.linkedInState');
  });

  it('tells the user to verify their LinkedIn email when the backend refuses it', () => {
    const component = run({ code: 'abc', state: 'issued' }, true, 403);

    expect(component.error).toBe('auth.error.linkedInEmailUnverified');
  });

  it('points a member whose email already has an account to their existing sign-in method', () => {
    const component = run({ code: 'abc', state: 'issued' }, true, 409, 'ACCOUNT_EXISTS');

    expect(component.error).toBe('auth.error.linkedInAccountExists');
  });

  it('offers a plain retry for a sign-in collision', () => {
    const component = run({ code: 'abc', state: 'issued' }, true, 409);

    expect(component.error).toBe('auth.error.linkedInFailed');
  });

  it('offers a plain retry when provisioning fails', () => {
    const component = run({ code: 'abc', state: 'issued' }, true, 500);

    expect(component.error).toBe('auth.error.linkedInFailed');
  });

  it('rejects a callback with no state', () => {
    const component = run({ code: 'abc' }, false);

    expect(authService.consumeLinkedInState).toHaveBeenCalledWith(null);
    expect(authService.linkedinCallback).not.toHaveBeenCalled();
    expect(component.error).toBe('auth.error.linkedInState');
  });

  it('finishes a link started in settings without signing anyone in', () => {
    const component = run({ code: 'abc', state: 'from-backend' }, false, undefined, undefined, true);

    expect(linkApi.complete).toHaveBeenCalledWith('abc', REDIRECT_URI, 'from-backend');
    expect(authService.linkedinCallback).not.toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/settings'], { queryParams: { section: 'account' } });
    expect(component.error).toBe('');
  });

  it('explains a link refused because the LinkedIn account belongs to another account', () => {
    const component = run({ code: 'abc', state: 'from-backend' }, false, 409, 'LINKEDIN_LINKED_ELSEWHERE', true);

    expect(component.error).toBe('settings.linkedIn.error.linkedElsewhere');
  });

  it('asks to start again when the backend refuses the link state', () => {
    const component = run({ code: 'abc', state: 'from-backend' }, false, 403, undefined, true);

    expect(component.error).toBe('settings.linkedIn.error.expired');
  });
});
