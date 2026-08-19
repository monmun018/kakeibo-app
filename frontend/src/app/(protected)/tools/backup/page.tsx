import { Metadata } from 'next';
import { BackupScreen } from '../../../../features/backup';

export const metadata: Metadata = {
  title: 'Sao lưu & Phục hồi dữ liệu | Kakeibo',
  description: 'Đóng gói toàn bộ dữ liệu tài chính hoặc phục hồi từ file ZIP sao lưu',
};

export default function BackupPage() {
  return <BackupScreen />;
}
