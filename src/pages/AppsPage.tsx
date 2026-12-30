import type { PageProps } from '../App';
import { AppPicker } from '../AppPicker';
import { Note, Page } from '../ui';

export function AppsPage({ onBack }: PageProps) {
  return (
    <Page title="Apps" onBack={onBack}>
      <Note>
        Solo lee y toca las que marques. Lo que se vea en ellas se le manda al modelo, así que deja fuera las que tengan
        cosas privadas.
      </Note>
      <AppPicker />
    </Page>
  );
}
