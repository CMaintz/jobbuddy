import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import type { Mocked } from 'vitest';
import { LinkedInLinkApiService } from '../../core/api/linkedin-link.api';
import { AuthService } from '../../core/auth/auth.service';
import { environment } from '../../../environments/environment';
import { spyObj } from '../../../testing/spy-obj';
import { LinkedInLinkPanelComponent } from './linkedin-link-panel.component';

describe('LinkedInLinkPanelComponent', () => {
  let api: Mocked<LinkedInLinkApiService>;
  let auth: Mocked<AuthService>;
  let fixture: ComponentFixture<LinkedInLinkPanelComponent>;
  const configuredClientId = environment.linkedInClientId;

  beforeEach(() => { environment.linkedInClientId = 'client-1'; });
  afterEach(() => { environment.linkedInClientId = configuredClientId; });

  function render(linked: boolean, hosted = true): HTMLElement {
    api = spyObj<LinkedInLinkApiService>(['isLinked', 'start', 'unlink']);
    api.isLinked.mockReturnValue(of(linked));
    auth = spyObj<AuthService>(['canSignOut', 'buildLinkedInLinkUrl', 'linkedInRedirectUri']);
    auth.canSignOut.mockReturnValue(hosted);
    auth.linkedInRedirectUri.mockReturnValue('https://app.example.com/auth/linkedin/callback');
    TestBed.configureTestingModule({
      imports: [LinkedInLinkPanelComponent, TranslateModule.forRoot()],
      providers: [
        { provide: LinkedInLinkApiService, useValue: api },
        { provide: AuthService, useValue: auth },
      ],
    });
    fixture = TestBed.createComponent(LinkedInLinkPanelComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('sends the user to LinkedIn with the state the backend bound to them', () => {
    render(false);
    api.start.mockReturnValue(of('backend-state'));
    auth.buildLinkedInLinkUrl.mockReturnValue('https://www.linkedin.com/oauth/v2/authorization?state=backend-state');
    const redirect = vi.spyOn(fixture.componentInstance as unknown as { redirect: (u: string) => void }, 'redirect')
      .mockImplementation(() => undefined);

    fixture.componentInstance.link();

    expect(auth.buildLinkedInLinkUrl)
      .toHaveBeenCalledWith('https://app.example.com/auth/linkedin/callback', 'backend-state');
    expect(redirect).toHaveBeenCalledWith('https://www.linkedin.com/oauth/v2/authorization?state=backend-state');
  });

  it('keeps LinkedIn linked and says why when it is the only way to sign in', () => {
    const el = render(true);
    api.unlink.mockReturnValue(throwError(() =>
      new HttpErrorResponse({ status: 409, error: { code: 'LINKEDIN_ONLY_SIGN_IN_METHOD' } })));

    fixture.componentInstance.unlink();
    fixture.detectChanges();

    expect(fixture.componentInstance.linked()).toBe(true);
    expect(el.querySelector('[data-testid="linkedin-link-error"]')?.textContent)
      .toContain('settings.linkedIn.error.onlySignInMethod');
  });

  it('shows nothing in the desktop app, which has no LinkedIn sign-in', () => {
    const el = render(false, false);

    expect(api.isLinked).not.toHaveBeenCalled();
    expect(el.querySelector('[data-testid="linkedin-link"]')).toBeNull();
  });
});
