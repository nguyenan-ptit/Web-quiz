import { useMemo } from 'react';
import QRCode from 'qrcode';

/**
 * Mã QR vẽ bằng SVG. Luôn nền trắng, ô đen (kể cả giao diện tối) vì nhiều
 * ứng dụng camera không đọc được QR đảo màu.
 */
export function QrCode({
  value,
  size = 184,
  label,
}: {
  value: string;
  size?: number;
  label: string;
}) {
  const { path, n } = useMemo(() => {
    const qr = QRCode.create(value, { errorCorrectionLevel: 'M' });
    const count = qr.modules.size;
    let d = '';
    for (let y = 0; y < count; y++)
      for (let x = 0; x < count; x++) if (qr.modules.get(x, y)) d += `M${x} ${y}h1v1h-1z`;
    return { path: d, n: count };
  }, [value]);
  const quiet = 4; // vùng trắng bắt buộc quanh mã
  const box = n + quiet * 2;
  return (
    <svg
      className="qr"
      role="img"
      aria-label={label}
      width={size}
      height={size}
      viewBox={`${-quiet} ${-quiet} ${box} ${box}`}
      shapeRendering="crispEdges"
    >
      <rect x={-quiet} y={-quiet} width={box} height={box} fill="#fff" />
      <path d={path} fill="#000" />
    </svg>
  );
}
