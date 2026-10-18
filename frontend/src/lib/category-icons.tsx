"use client";

import {
  Bike,
  BookOpen,
  BriefcaseBusiness,
  Car,
  CircleHelp,
  Ellipsis,
  Gamepad2,
  Gift,
  Heart,
  House,
  Landmark,
  Repeat,
  RotateCcw,
  Shield,
  ShoppingBag,
  Smartphone,
  Train,
  TrendingUp,
  Utensils,
  Wallet,
  Zap,
} from "lucide-react";
import type { LucideIcon } from "lucide-react";

export const ICON_OPTIONS = [
  "utensils",
  "train",
  "car",
  "motorbike",
  "shopping-bag",
  "bolt",
  "home",
  "smartphone",
  "shield",
  "landmark",
  "gamepad",
  "repeat",
  "wallet",
  "gift",
  "briefcase",
  "trending-up",
  "rotate-ccw",
  "heart",
  "book",
  "dots",
] as const;

const ICON_MAP: Record<string, LucideIcon> = {
  utensils: Utensils,
  train: Train,
  car: Car,
  motorbike: Bike,
  "shopping-bag": ShoppingBag,
  bolt: Zap,
  home: House,
  smartphone: Smartphone,
  shield: Shield,
  landmark: Landmark,
  gamepad: Gamepad2,
  repeat: Repeat,
  wallet: Wallet,
  gift: Gift,
  briefcase: BriefcaseBusiness,
  "trending-up": TrendingUp,
  "rotate-ccw": RotateCcw,
  heart: Heart,
  book: BookOpen,
  dots: Ellipsis,
};

export function getCategoryIcon(key?: string | null): LucideIcon {
  if (!key) return CircleHelp;
  return ICON_MAP[key.toLowerCase()] ?? CircleHelp;
}
