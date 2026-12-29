import { useEffect, useState } from 'react';

import PhoneAgent from '../modules/phone-agent';
import { useStored } from './storage';
import { messageOf } from './ui';

export type Model = {
  id: string;
  name: string;
  /** Dólares por millón de tokens. */
  inputPrice: number;
  outputPrice: number;
  /** Si acepta imágenes. */
  images: boolean;
  /** Si acepta el ajuste de razonamiento. */
  reasoning: boolean;
};

// Los precios y lo que acepta cada uno se completan con la lista de OpenRouter.
const unknown = { inputPrice: 0, outputPrice: 0, images: false, reasoning: false };

export const DEFAULT_MODEL: Model = { id: 'anthropic/claude-sonnet-5.6', name: 'Claude Sonnet 5.6', ...unknown };

// Kotlin lee el modelo guardado, también cuando empiezas desde el botón flotante: tiene que haber uno.
if (PhoneAgent.getItem('model') === null) PhoneAgent.setItem('model', JSON.stringify(DEFAULT_MODEL));

export const SUGGESTED_IDS = [DEFAULT_MODEL.id, 'anthropic/claude-haiku-5.5', 'openai/gpt-6-luna'];

type ApiModel = {
  id: string;
  name: string;
  architecture?: { input_modalities?: string[] };
  supported_parameters?: string[];
  /** Dólares por token, como texto. */
  pricing?: { prompt?: string; completion?: string };
};

/** Los modelos de OpenRouter que aceptan herramientas. La lista es pública: no lleva tu llave. */
async function fetchModels(): Promise<Model[]> {
  const response = await fetch('https://openrouter.ai/api/v1/models?supported_parameters=tools');
  if (!response.ok) throw new Error(`OpenRouter respondió con un error (${response.status}).`);
  const { data } = (await response.json()) as { data: ApiModel[] };
  return data
    .filter((model) => model.supported_parameters?.includes('tools'))
    .map((model) => ({
      id: model.id,
      name: model.name,
      inputPrice: Number(model.pricing?.prompt ?? 0) * 1_000_000,
      outputPrice: Number(model.pricing?.completion ?? 0) * 1_000_000,
      images: model.architecture?.input_modalities?.includes('image') ?? false,
      reasoning: model.supported_parameters?.includes('reasoning') ?? false,
    }));
}

/** La lista de modelos, con los sugeridos primero. */
export function useModels() {
  const [models, setModels] = useState<Model[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    setError(null);
    try {
      const all = await fetchModels();
      const rank = (model: Model) => (SUGGESTED_IDS.includes(model.id) ? SUGGESTED_IDS.indexOf(model.id) : 99);
      setModels(all.sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name)));
    } catch (caught) {
      setError(`No pude traer la lista de modelos. ${messageOf(caught)}`);
    }
  }

  useEffect(() => {
    void load();
  }, []);

  return { models, error, reload: load };
}

export function useChosenModel() {
  return useStored<Model>('model', DEFAULT_MODEL);
}

export function priceOf(model: Model): string {
  // Los que eligen otro modelo por ti traen un precio negativo.
  if (model.inputPrice < 0) return 'Precio variable';
  if (model.inputPrice === 0 && model.outputPrice === 0) return 'Gratis';
  return `US$${short(model.inputPrice)} de entrada y US$${short(model.outputPrice)} de salida, por millón de tokens`;
}

function short(price: number): string {
  return String(Number(price.toFixed(2)));
}
