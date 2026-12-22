# Choosing a direction for Kakeibo

Use this for design reviews and broad changes. A focused repair can keep the existing direction. Follow the [UI policy](../../../../docs/40_standards/frontend/ui-ux-language-policy.md) and inspect the [screen pattern](screen-patterns.md) before choosing components.

## Start with a decision

Describe the user, the question they need to answer and the first piece of evidence they should see. For a redesign, give a short rationale covering these five points. Keep it proportional to the request.

| Question | Example for a monthly overview |
| --- | --- |
| What is the user deciding? | Someone reviewing household spending wants to know how this month is going. |
| What should it feel like? | Calm while scanning, precise about dates, amounts and exceptions. |
| What familiar habit helps? | Borrow the order of a household ledger. Keep the period and currency beside the figures and group related entries. |
| Where does attention go first? | Lead with one financial result. Show the values behind it next, then the existing trend for context. |
| What detail makes the task recognizable? | Align signed amounts so someone can scan the movement of money without opening each entry. |

## Check for a generic design

Cover the title and logo. Can the reader tell what happened to their money, which period is shown and what they can do next? Name the specific cue that is missing. A reusable shell or a simple settings form can be entirely appropriate.

For example, a prominent search panel above rows of “records” hides the purpose of a recent spending view. Lead with dated entries, keep the payee and signed amount visible on touch, and move search into a supporting role. Preserve existing filters and row actions. A paper texture or additional chart would leave the original problem intact.

## Compare the result

Use the same synthetic data, locale, viewport and interaction state before and after. In the first three seconds, identify the primary fact or action. Check that the next useful detail remains reachable. A warning deserves emphasis when the data warrants it. Pair its color with text, a sign or a labeled icon.

If the task already reads clearly, say what works and leave it alone. When only a description is supplied, attribute observations to that description and separate proposed checks from actual findings.
