import { NativeModule, requireNativeModule } from 'expo';

export type PhoneInfo = {
  appName: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  apiLevel: number;
};

/** Lo que TypeScript puede pedirle a Kotlin. Cada función existe con el mismo nombre en PhoneAgentModule.kt. */
declare class PhoneAgentModule extends NativeModule {
  hello(who: string): string;
  getPhoneInfo(): PhoneInfo;
}

export default requireNativeModule<PhoneAgentModule>('PhoneAgent');
