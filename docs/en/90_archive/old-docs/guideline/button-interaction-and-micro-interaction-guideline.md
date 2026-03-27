# Button Interaction & Micro-Interaction Guideline (Markdown)

## 📌 Purpose

Provide a clear, consistent, and modern guideline for designing button interactions, states, timeline, and highlight feedback.
Use this as reference for component implementation across platforms.

---

## 🔹 Button States (Essential)

Each button should support the following states: ([Nielsen Norman Group][1])

1. **Default / Enabled**

   * Visible clickable state.
   * High contrast color to indicate action is possible.

2. **Hover / Highlight** *(desktop only)*

   * Indicates mouseover to confirm interactivity.

3. **Pressed / Active**

   * Shows feedback while user is actively clicking/tapping.

4. **Disabled**

   * Indicates button is not actionable (not enough input, etc.).

5. **Loading**

   * Indicates action is processing.
   * Optional for long operations.

6. **Success / Completed**

   * Shows action finished successfully.
   * Can include an icon (check mark) or color change.

---

## 🎯 Micro-Interaction Structure

Buttons should follow a micro-interaction pattern: ([The Interaction Design Foundation][2])

1. **Trigger** – User action (click/tap).
2. **Rules** – System logic (validate, send request).
3. **Feedback** – Visual indication of state change.
4. **Loop/Mode** – Duration and next state transitions.

---

## 🕐 Timing & Animation

| Interaction            | Effect                                   | Typical Duration                          |
| ---------------------- | ---------------------------------------- | ----------------------------------------- |
| **Hover Highlight**    | subtle style change (background, shadow) | **150–250ms** ([FrontendTools.tech][3])   |
| **Pressed Feedback**   | click/tap depression effect              | **80–150ms** ([LogRocket Blog][4])        |
| **Immediate Feedback** | UI acknowledges user action              | **< 0.3s** ([Medium][5])                  |
| **Success Feedback**   | icon/color change to √ or done           | **300–600ms** ([Nielsen Norman Group][1]) |
| **Loading Indicator**  | spinner/progress (when needed)           | variable (avoid >5s) ([Medium][5])        |

> **Notes:**
>
> * Micro-animations should feel responsive + not block further actions. ([Medium][5])
> * Keep transitions smooth (easing) and consistent across views.

---

## 🎨 Visual Feedback Guidelines

### 🟢 Default / Enabled

* Solid color or high-contrast against background.
* Clear label describing action (no ambiguous text). ([Nielsen Norman Group][1])

### 🔵 Hover (desktop)

* Slight color brightening or shadow lift.
* Indicates the UI is interactive. ([FrontendTools.tech][3])

### 🔘 Pressed

* Slight press/scale down.
* Inset shadow or darker tone to mimic physical button.

### ⚪ Disabled

* Lower opacity, muted color.
* No hover or pressed effect. ([LogRocket Blog][4])

### 🔄 Loading

* Replace label with spinner or small animation.
* Optional label like `Saving…` if long.
* Allow user to cancel if operation is long.

### ✅ Success

* Color change (e.g., green) + check mark icon.
* Quick animation to confirm success.
* Briefly show icon before returning to default or next state. ([Nielsen Norman Group][1])

---

## 🔆 Highlight Feedback (After Action)

When action completes (e.g., form saved / row updated):

* **Flash background** or **brief highlight** on related UI element to draw attention.
* Example: flash light highlight → fade back to normal.
* Total highlight duration: **~800–1200ms**. ([uxpin.com][6])

---

## 🎛 Accessibility & Best Practices

* All button states must be distinguishable via:

  * Color contrast (accessible ratios).
  * Shape/outline differences for color-blind users.
* Provide **focus state** for keyboard navigation. ([LogRocket Blog][4])

---

## 🧪 General Rules

* Consistency: Use same animation timing across product screens. ([UX Design Institute][7])
* Purposeful motion: only animate for feedback, not decoration.
* Interruptible: allow users to continue action message next step (no blocking).
* Responsive: works with touch, mouse, keyboard. ([longjtbd.substack.com][8])

---

## ✔ Labeling & Copy

* Use clear, action-oriented text (e.g., `Save`, `Submit`, `Update`). ([Nielsen Norman Group][1])
* Avoid vague text like `Click` or `Next`. ([Nielsen Norman Group][1])