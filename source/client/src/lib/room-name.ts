// Tên hiển thị trong phòng được nhớ theo từng tài khoản, để người đăng nhập sau
// trên cùng trình duyệt không thừa hưởng tên của người trước.
const LEGACY_KEY = 'quiz.name';
const key = (userId: number) => `quiz.name.${userId}`;

export function loadRoomName(user: { id: number; displayName: string }): string {
  localStorage.removeItem(LEGACY_KEY);
  return localStorage.getItem(key(user.id)) || user.displayName;
}

export function saveRoomName(userId: number, name: string) {
  localStorage.setItem(key(userId), name.trim());
}
