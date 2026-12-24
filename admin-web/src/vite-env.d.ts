/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 仅用于构建期/开发期读取；运行时 API 统一走同源 `/api` 代理 */
  readonly VITE_API_PROXY_TARGET?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
