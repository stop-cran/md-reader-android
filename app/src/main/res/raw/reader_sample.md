# MD Reader

Read **Markdown** with comfortable justified paragraphs. Long-press ordinary text to select a word and extend the selection within this block. Move your finger before the long-press threshold to scroll, including when starting on a [sample link](https://example.com/guide.md#reading).

This bundled document demonstrates the reading surface. Opening files, saving documents offline, navigation and reader settings arrive in later roadmap items. Link taps currently report the target; long-press a link to copy its URL.

## Inline formatting

Use *emphasis*, **strong emphasis**, ~~strikethrough~~ and `inline code`. An automatic link: https://example.com. Raw HTML stays inert: <b>not rendered as HTML</b>.

## Lists and quotes

- A bullet item
- Another item with a [relative link](../notes.md)
  - A nested item

3. An ordered list starting at three
4. The next item

- [x] A completed task
- [ ] A pending task

> A block quote containing selectable text.
>
> Another paragraph in the same quote.

## Tables

| Feature | Behavior | Notes |
| :--- | :---: | ---: |
| Paragraphs | Justified | Optional left-alignment hook |
| Tables | Horizontal scroll | [Details](tables.md) |
| Code | Monospace | No automatic wrapping |

## Code

```kotlin
val reader = MarkdownReader(markdown, sourceIdentity, onLink = { source, target -> navigate(source, target) })
```

---

## Image placeholder

![A landscape image](landscape.png)

Images are placeholders here; this reader never fetches remote content.

## Duplicate heading

The first heading has anchor `duplicate-heading`.

## Duplicate heading

The next heading has anchor `duplicate-heading-1`.

## 日本語 and café

Non-ASCII letters remain in heading anchors.
