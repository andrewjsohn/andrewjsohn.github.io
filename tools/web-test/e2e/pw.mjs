// Playwright from wherever it's installed (ESM imports ignore NODE_PATH; require doesn't).
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
export const { chromium, devices } = require('playwright');
