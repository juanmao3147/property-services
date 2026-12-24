import path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))

export const E2E_DIR = path.resolve(here, '..')
export const AUTH_DIR = path.join(E2E_DIR, '.auth')
export const RESULTS_DIR = path.join(E2E_DIR, 'results')
export const SCREENSHOT_DIR = process.env.E2E_SCREENSHOT_DIR ?? path.resolve(E2E_DIR, '../../docs/screenshots')

/** 管理端 preview（production build，独立端口 4184） */
export const BASE_URL = process.env.E2E_BASE_URL ?? 'http://127.0.0.1:4184'
/** 独立后端（18084，独立库 property_services_ui） */
export const API_URL = process.env.E2E_API_URL ?? 'http://127.0.0.1:18084'

export const DEMO_PASSWORD = 'Prop@123'
