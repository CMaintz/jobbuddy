import { TestBed } from '@angular/core/testing';
import { JbButtonComponent } from './jb-button.component';

describe('JbButtonComponent', () => {
  function renderButton(small: boolean): string[] {
    const fixture = TestBed.createComponent(JbButtonComponent);
    fixture.componentRef.setInput('small', small);
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('button');
    return Array.from(button.classList);
  }

  // Tailwind orders utilities by its own stylesheet, not by class-attribute order, so a
  // default padding class left next to the small one wins and the small size never shows.
  it('gives a small button only the small padding', () => {
    const classes = renderButton(true);
    expect(classes).toEqual(expect.arrayContaining(['py-1', 'px-2']));
    expect(classes).not.toContain('py-1.5');
    expect(classes).not.toContain('px-2.5');
  });

  it('keeps the default padding on a regular button', () => {
    const classes = renderButton(false);
    expect(classes).toEqual(expect.arrayContaining(['py-1.5', 'px-2.5']));
    expect(classes).not.toContain('py-1');
    expect(classes).not.toContain('px-2');
  });
});
