import { bffRequest } from "../../lib/bff-request";
import type {
  Notification,
  NotificationListQuery,
  NotificationPage,
  UnreadCount,
} from "./model";

type NotificationDto = {
  id: string;
  type: Notification["type"];
  category: Notification["category"];
  priority: Notification["priority"];
  contentParams?: Record<string, unknown>;
  actionType?: Notification["actionType"];
  actionParams?: Record<string, unknown>;
  createdAt: string;
  read: boolean;
};

type NotificationPageDto = {
  items: NotificationDto[];
  page: number;
  size: number;
  total: number;
};

type UnreadCountDto = {
  count: number;
};

function mapNotificationDto(dto: NotificationDto): Notification {
  return {
    id: dto.id,
    type: dto.type,
    category: dto.category,
    priority: dto.priority,
    contentParams: dto.contentParams ?? {},
    actionType: dto.actionType ?? null,
    actionParams: dto.actionParams ?? {},
    createdAt: dto.createdAt,
    read: dto.read,
  };
}

function mapNotificationPageDto(dto: NotificationPageDto): NotificationPage {
  return {
    items: (dto.items ?? []).map(mapNotificationDto),
    page: dto.page,
    size: dto.size,
    total: dto.total,
  };
}

export async function listNotifications(query?: NotificationListQuery): Promise<NotificationPage> {
  const params = new URLSearchParams();
  const page = query?.page ?? 0;
  const size = query?.size ?? 20;
  const filter = query?.filter ?? "ALL";
  params.set("page", String(page));
  params.set("size", String(size));
  params.set("filter", filter);

  const dto = await bffRequest<NotificationPageDto>(`/notifications?${params.toString()}`);
  return mapNotificationPageDto(dto);
}

export async function getUnreadCount(): Promise<UnreadCount> {
  const dto = await bffRequest<UnreadCountDto>("/notifications/unread-count");
  return { count: dto.count };
}

export async function markNotificationAsRead(id: string): Promise<void> {
  await bffRequest<void>(`/notifications/${encodeURIComponent(id)}/read`, {
    method: "PATCH",
  });
}

export async function markAllNotificationsAsRead(): Promise<void> {
  await bffRequest<void>("/notifications/read-all", {
    method: "POST",
  });
}

export async function dismissNotification(id: string): Promise<void> {
  await bffRequest<void>(`/notifications/${encodeURIComponent(id)}/dismiss`, {
    method: "POST",
  });
}

export async function dismissAllNotifications(): Promise<void> {
  await bffRequest<void>("/notifications/dismiss-all", {
    method: "POST",
  });
}
