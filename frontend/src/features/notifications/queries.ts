import {
  type InfiniteData,
  type QueryClient,
  type QueryKey,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { getQueryClient } from "../../lib/query-client";
import {
  dismissAllNotifications,
  dismissNotification,
  getUnreadCount,
  listNotifications,
  markAllNotificationsAsRead,
  markNotificationAsRead,
} from "./api";
import type { NotificationFilter, NotificationPage, UnreadCount } from "./model";

export const notificationKeys = {
  all: ["notifications"] as const,
  unreadCount: () => [...notificationKeys.all, "unread-count"] as const,
  lists: () => [...notificationKeys.all, "list"] as const,
  list: (filter: NotificationFilter) => [...notificationKeys.all, "list", filter] as const,
};

function useSafeQueryClient(customClient?: QueryClient): QueryClient {
  if (customClient) return customClient;
  try {
    return useQueryClient();
  } catch {
    return getQueryClient();
  }
}

function restoreNotificationLists(
  queryClient: QueryClient,
  lists: [QueryKey, InfiniteData<NotificationPage> | undefined][],
) {
  for (const [queryKey, data] of lists) {
    queryClient.setQueryData(queryKey, data);
  }
}

export function useUnreadNotificationCount(client?: QueryClient) {
  const queryClient = useSafeQueryClient(client);
  return useQuery(
    {
      queryKey: notificationKeys.unreadCount(),
      queryFn: getUnreadCount,
      refetchInterval: 60_000,
    },
    queryClient,
  );
}

export function useNotifications(
  filter: NotificationFilter = "ALL",
  enabled = true,
  client?: QueryClient,
) {
  const queryClient = useSafeQueryClient(client);
  return useInfiniteQuery(
    {
      queryKey: notificationKeys.list(filter),
      queryFn: ({ pageParam = 0 }) =>
        listNotifications({ page: pageParam as number, size: 20, filter }),
      initialPageParam: 0,
      getNextPageParam: (last) =>
        (last.page + 1) * last.size < last.total ? last.page + 1 : undefined,
      enabled,
    },
    queryClient,
  );
}

export function useMarkNotificationAsReadMutation(client?: QueryClient) {
  const queryClient = useSafeQueryClient(client);

  return useMutation(
    {
      mutationFn: (id: string) => markNotificationAsRead(id),
      onMutate: async (id: string) => {
        await queryClient.cancelQueries({ queryKey: notificationKeys.all });

        const previousCount = queryClient.getQueryData<UnreadCount>(
          notificationKeys.unreadCount(),
        );
        const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
          queryKey: notificationKeys.lists(),
        });

        let wasUnread = false;
        for (const [, listData] of previousLists) {
          if (listData?.pages) {
            for (const page of listData.pages) {
              const found = page.items.find((item) => item.id === id);
              if (found && !found.read) {
                wasUnread = true;
                break;
              }
            }
          }
          if (wasUnread) break;
        }

        if (wasUnread && previousCount) {
          queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), {
            count: Math.max(0, previousCount.count - 1),
          });
        }

        queryClient.setQueriesData<InfiniteData<NotificationPage>>(
          { queryKey: notificationKeys.lists() },
          (old) => {
            if (!old) return old;
            return {
              ...old,
              pages: old.pages.map((page) => ({
                ...page,
                items: page.items.map((item) =>
                  item.id === id ? { ...item, read: true } : item,
                ),
              })),
            };
          },
        );

        return { previousCount, previousLists };
      },
      onError: (_error, _id, context) => {
        if (context?.previousLists) {
          restoreNotificationLists(queryClient, context.previousLists);
        }
        if (context?.previousCount !== undefined) {
          queryClient.setQueryData(notificationKeys.unreadCount(), context.previousCount);
        }
      },
      onSettled: () => {
        queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
      },
    },
    queryClient,
  );
}

export function useMarkAllNotificationsAsReadMutation(client?: QueryClient) {
  const queryClient = useSafeQueryClient(client);

  return useMutation(
    {
      mutationFn: () => markAllNotificationsAsRead(),
      onMutate: async () => {
        await queryClient.cancelQueries({ queryKey: notificationKeys.all });

        const previousCount = queryClient.getQueryData<UnreadCount>(
          notificationKeys.unreadCount(),
        );
        const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
          queryKey: notificationKeys.lists(),
        });

        queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), {
          count: 0,
        });

        queryClient.setQueriesData<InfiniteData<NotificationPage>>(
          { queryKey: notificationKeys.lists() },
          (old) => {
            if (!old) return old;
            return {
              ...old,
              pages: old.pages.map((page) => ({
                ...page,
                items: page.items.map((item) => ({ ...item, read: true })),
              })),
            };
          },
        );

        return { previousCount, previousLists };
      },
      onError: (_error, _variables, context) => {
        if (context?.previousLists) {
          restoreNotificationLists(queryClient, context.previousLists);
        }
        if (context?.previousCount !== undefined) {
          queryClient.setQueryData(notificationKeys.unreadCount(), context.previousCount);
        }
      },
      onSettled: () => {
        queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
      },
    },
    queryClient,
  );
}

export function useDismissNotificationMutation(client?: QueryClient) {
  const queryClient = useSafeQueryClient(client);

  return useMutation(
    {
      mutationFn: (id: string) => dismissNotification(id),
      onMutate: async (id: string) => {
        await queryClient.cancelQueries({ queryKey: notificationKeys.all });

        const previousCount = queryClient.getQueryData<UnreadCount>(
          notificationKeys.unreadCount(),
        );
        const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
          queryKey: notificationKeys.lists(),
        });

        let wasUnread = false;
        for (const [, listData] of previousLists) {
          if (listData?.pages) {
            for (const page of listData.pages) {
              const found = page.items.find((item) => item.id === id);
              if (found && !found.read) {
                wasUnread = true;
                break;
              }
            }
          }
          if (wasUnread) break;
        }

        if (wasUnread && previousCount) {
          queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), {
            count: Math.max(0, previousCount.count - 1),
          });
        }

        queryClient.setQueriesData<InfiniteData<NotificationPage>>(
          { queryKey: notificationKeys.lists() },
          (old) => {
            if (!old) return old;
            return {
              ...old,
              pages: old.pages.map((page) => {
                const hasItem = page.items.some((item) => item.id === id);
                return {
                  ...page,
                  items: page.items.filter((item) => item.id !== id),
                  total: hasItem ? Math.max(0, page.total - 1) : page.total,
                };
              }),
            };
          },
        );

        return { previousCount, previousLists };
      },
      onError: (_error, _id, context) => {
        if (context?.previousLists) {
          restoreNotificationLists(queryClient, context.previousLists);
        }
        if (context?.previousCount !== undefined) {
          queryClient.setQueryData(notificationKeys.unreadCount(), context.previousCount);
        }
      },
      onSettled: () => {
        queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
      },
    },
    queryClient,
  );
}

export function useDismissAllNotificationsMutation(client?: QueryClient) {
  const queryClient = useSafeQueryClient(client);

  return useMutation(
    {
      mutationFn: () => dismissAllNotifications(),
      onMutate: async () => {
        await queryClient.cancelQueries({ queryKey: notificationKeys.all });

        const previousCount = queryClient.getQueryData<UnreadCount>(
          notificationKeys.unreadCount(),
        );
        const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
          queryKey: notificationKeys.lists(),
        });

        queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), {
          count: 0,
        });

        queryClient.setQueriesData<InfiniteData<NotificationPage>>(
          { queryKey: notificationKeys.lists() },
          (old) => {
            if (!old) return old;
            return {
              ...old,
              pages: old.pages.map((page) => ({
                ...page,
                items: [],
                total: 0,
              })),
            };
          },
        );

        return { previousCount, previousLists };
      },
      onError: (_error, _variables, context) => {
        if (context?.previousLists) {
          restoreNotificationLists(queryClient, context.previousLists);
        }
        if (context?.previousCount !== undefined) {
          queryClient.setQueryData(notificationKeys.unreadCount(), context.previousCount);
        }
      },
      onSettled: () => {
        queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
      },
    },
    queryClient,
  );
}

export {
  useMarkNotificationAsReadMutation as useMarkAsReadMutation,
  useMarkAllNotificationsAsReadMutation as useMarkAllAsReadMutation,
  useDismissNotificationMutation as useDismissMutation,
  useDismissAllNotificationsMutation as useDismissAllMutation,
};
