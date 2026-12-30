import type { PageProps } from '../App';
import { DebugTools } from '../DebugTools';
import { Page } from '../ui';

export function ToolsPage({ onBack }: PageProps) {
  return (
    <Page title="Pruebas" onBack={onBack}>
      <DebugTools />
    </Page>
  );
}
