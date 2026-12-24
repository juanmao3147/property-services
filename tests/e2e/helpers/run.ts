import fs from 'node:fs'
import path from 'node:path'
import { AUTH_DIR } from './paths'

export interface SessionUser {
  id: number
  username: string
  realName?: string | null
  nickname?: string | null
  phone?: string | null
  communityId?: number | null
  communityName?: string | null
  roles: string[]
}

export interface Session {
  token: string
  user: SessionUser
}

export interface Sessions {
  admin: Session
  staff: Session
  owner1: Session
}

export interface RunInfo {
  runId: string
  startedAt: string
  baseUrl: string
  apiUrl: string
  /** Asia/Shanghai 当天 yyyy-MM-dd（种子/业务日期基准） */
  today: string
  /** 一个尚无账单的历史账期（当前月 − 3），供账单生成用例使用 */
  billingPeriod: string
}

export interface SeedInfo {
  communities: Array<{ id: number; name: string }>
  buildings: Array<Record<string, unknown>>
  owner1Rooms: Array<Record<string, unknown>>
  users: Array<Record<string, unknown>>
}

export function readRun(): RunInfo {
  return JSON.parse(fs.readFileSync(path.join(AUTH_DIR, 'run.json'), 'utf8')) as RunInfo
}

export function readSessions(): Sessions {
  return JSON.parse(fs.readFileSync(path.join(AUTH_DIR, 'sessions.json'), 'utf8')) as Sessions
}

export function readSeed(): SeedInfo {
  return JSON.parse(fs.readFileSync(path.join(AUTH_DIR, 'seed.json'), 'utf8')) as SeedInfo
}
