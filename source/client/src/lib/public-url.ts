/**
 * Địa chỉ công khai để người khác mở được (mã QR, liên kết mời, liên kết chia sẻ bộ đề).
 * Đặt VITE_PUBLIC_URL (vd URL Cloudflare Tunnel) để không phụ thuộc trang đang mở bằng localhost.
 */
const configured = (import.meta.env.VITE_PUBLIC_URL as string | undefined)
  ?.trim()
  .replace(/\/+$/, '');

export function publicOrigin(): string {
  return configured || window.location.origin;
}

export function publicUrl(path: string): string {
  return publicOrigin() + (path.startsWith('/') ? path : `/${path}`);
}

/** Liên kết trỏ về localhost thì thiết bị khác không mở được. */
export function isLocalOnly(): boolean {
  return ['localhost', '127.0.0.1', '[::1]'].includes(new URL(publicOrigin()).hostname);
}
