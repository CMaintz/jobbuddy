import { Component, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { TranslateModule } from '@ngx-translate/core';
import { JbButtonComponent } from '../../shared/components/jb-button/jb-button.component';
import { LinkedInLinkApiService } from '../../core/api/linkedin-link.api';
import { AuthService } from '../../core/auth/auth.service';
import { environment } from '../../../environments/environment';

/** The backend's code for an unlink that would leave the account with no way to sign in. */
const ONLY_SIGN_IN_METHOD = 'LINKEDIN_ONLY_SIGN_IN_METHOD';

/**
 * Link LinkedIn to this account so it can be used to sign in. LinkedIn sign-in never links an
 * existing account by email, so this, done while signed in, is the only way to add it. Hidden in
 * the desktop app and wherever LinkedIn sign-in is not configured.
 */
@Component({
  selector: 'app-linkedin-link-panel',
  imports: [TranslateModule, JbButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './linkedin-link-panel.component.html'
})
export class LinkedInLinkPanelComponent implements OnInit {
  private api = inject(LinkedInLinkApiService);
  private auth = inject(AuthService);
  readonly available = this.auth.canSignOut() && !!environment.linkedInClientId;

  linked = signal<boolean | null>(null);
  busy = signal(false);
  error = signal('');

  ngOnInit(): void {
    if (!this.available) return;
    this.api.isLinked().subscribe({ next: linked => this.linked.set(linked) });
  }

  link(): void {
    this.busy.set(true);
    this.error.set('');
    this.api.start().subscribe({
      next: state => this.redirect(this.auth.buildLinkedInLinkUrl(this.auth.linkedInRedirectUri(), state)),
      error: () => { this.error.set('settings.linkedIn.error.failed'); this.busy.set(false); }
    });
  }

  unlink(): void {
    this.busy.set(true);
    this.error.set('');
    this.api.unlink().subscribe({
      next: () => { this.linked.set(false); this.busy.set(false); },
      error: (e: HttpErrorResponse) => {
        this.error.set(e?.error?.code === ONLY_SIGN_IN_METHOD
          ? 'settings.linkedIn.error.onlySignInMethod'
          : 'settings.linkedIn.error.unlinkFailed');
        this.busy.set(false);
      }
    });
  }

  /** Its own method so a test can stand in for leaving the page. */
  protected redirect(url: string): void {
    window.location.href = url;
  }
}
