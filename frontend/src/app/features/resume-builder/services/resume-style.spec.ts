import { INITIAL_SETTINGS, ResumeSettings } from '../models/resume-builder.models';
import { styleToSettings } from './resume-style';

describe('styleToSettings', () => {
  const base: ResumeSettings = {
    ...INITIAL_SETTINGS,
    leftColumn: [
      { id: 'summary', name: 'Summary', visible: true },
      { id: 'experience', name: 'Experience', visible: true },
      { id: 'education', name: 'Education', visible: false },
    ],
    rightColumn: [
      { id: 'skills', name: 'Skills', visible: true },
      { id: 'languages', name: 'Languages', visible: true },
    ],
    sectionTypography: { experience: { headingSize: 'lg', italic: true } },
  };

  // Bug caught: the hidden list is read as "also hide these", so a section she had hidden that the
  // patch leaves out stays hidden; or the order is applied to the wrong column.
  it('reorders the columns and makes the hidden list the whole truth', () => {
    const patch = styleToSettings(
      { mainOrder: ['experience', 'summary', 'education'], hidden: ['languages'] }, base);

    expect(patch.leftColumn).toEqual([
      { id: 'experience', name: 'Experience', visible: true },
      { id: 'summary', name: 'Summary', visible: true },
      { id: 'education', name: 'Education', visible: true },
    ]);
    expect(patch.rightColumn).toEqual([
      { id: 'skills', name: 'Skills', visible: true },
      { id: 'languages', name: 'Languages', visible: false },
    ]);
  });

  // Bug caught: a design field lands on the wrong setting (text size on the font, a section's
  // scale on its heading size), so the preview and the saved draft disagree.
  it('maps theme and section style fields onto the settings the builder stores', () => {
    const patch = styleToSettings({
      theme: { color: '#334455', font: 'Lora', scale: 0.85, lineSpacing: 1.3, sectionSpacing: 12 },
      sectionStyles: { experience: { bold: true, scale: 0.9, font: 'Lato' } },
    }, base);

    expect(patch).toEqual({
      themeColor: '#334455',
      fontFamily: 'Lora',
      fontSize: 'sm',
      lineSpacing: 1.3,
      sectionSpacing: 12,
      sectionTypography: {
        experience: { headingSize: 'lg', italic: true, bold: true, sizeScale: 0.9, fontFamily: 'Lato' },
      },
    });
  });

  // Bug caught: an empty patch still writes the columns, wiping a layout edit made meanwhile.
  it('touches nothing the patch leaves out', () => {
    expect(styleToSettings({ theme: { textColor: '#111111' } }, base)).toEqual({ textColor: '#111111' });
  });
});
