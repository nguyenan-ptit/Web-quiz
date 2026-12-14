/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_MOCK_MODE?: string;
  /** URL công khai dùng cho mã QR và liên kết chia sẻ, vd https://xxx.trycloudflare.com */
  readonly VITE_PUBLIC_URL?: string;
}
