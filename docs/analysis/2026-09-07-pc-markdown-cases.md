# PC Markdown 렌더링 검증 입력

2026-09-07, 실제 PC MarkdownDocumentViewer에 입력한 39개 사례. 아래 코드 블록은 각각 독립적으로 렌더링했다.

## basic

````markdown
# Heading

**bold**, *italic*, `code`, ~~deleted~~

> quote

- parent
  - child

3. third
4. fourth

---
````

## gfm_table

````markdown
| Left | Center | Right |
| :--- | :---: | ---: |
| a | b | c |
````

## gfm_tasks

````markdown
- [x] Done
- [ ] Pending
````

## autolinks

````markdown
https://example.com and user@example.com
````

## reference_links

````markdown
[Reference][ref]

[ref]: ./other.md "Title"
````

## footnotes

````markdown
Text[^one]. Again[^one].

[^one]: Footnote body.
````

## hard_break_spaces

````markdown
First  
Second
````

## hard_break_backslash

````markdown
First\
Second
````

## soft_break

````markdown
First
Second
````

## entities_escapes

````markdown
&amp; &copy; \*literal\*
````

## highlight_javascript

````markdown
```javascript
const answer = 42;
```
````

## unknown_code_language

````markdown
```not-a-known-language
hello world
```
````

## explicit_anchor

````markdown
[Jump](#s02)

<a id="s02"></a>

## Target
````

## heading_anchor

````markdown
[Jump](#installation)

## Installation
````

## cross_document_anchor

````markdown
[Other section](./other.md#s02)
````

## html_break

````markdown
First<br>Second
````

## html_details

````markdown
<details>
<summary>More</summary>

Hidden **body**

</details>
````

## html_comment

````markdown
Visible

<!-- hidden editorial note -->
````

## html_image

````markdown
<img src="./image.png" width="100" alt="Sized image">
````

## html_table

````markdown
<table><tr><td colspan="2">Merged</td></tr></table>
````

## html_inline

````markdown
H<sub>2</sub>O x<sup>2</sup> <kbd>Ctrl</kbd> <mark>important</mark>
````

## math_inline

````markdown
Energy $E = mc^2$ and $\frac{1}{2}$
````

## math_block

````markdown
$$
\frac{a}{b}
$$
````

## github_alert

````markdown
> [!WARNING]
> Important warning.
````

## frontmatter

````markdown
---
title: Example
tags: [guide]
---

# Body
````

## wiki_link_embed

````markdown
[[Other Note]] and ![[diagram.png]]
````

## extended_markup

````markdown
==highlight== H~2~O x^2^ :smile:
````

## definition_list

````markdown
Term
: Definition
````

## toc_directive

````markdown
[TOC]

[[toc]]
````

## heading_attribute

````markdown
## Heading {#custom}
````

## toc_setext

````markdown
Setext heading
==============
````

## toc_indented

````markdown
  ## Indented heading
````

## toc_in_code

````markdown
```markdown
# Fake heading
```

## Real heading
````

## toc_formatted

````markdown
## **Bold** and `code`

## [Link](./other.md)

## A &amp; B
````

## toc_closing_hash

````markdown
## Heading ##
````

## toc_duplicate

````markdown
## Duplicate

First

## Duplicate

Second
````

## toc_quoted_heading

````markdown
> ## Quoted heading
````

## image_query

````markdown
![Image](./image.png?raw=1)
````

## encoded_markdown_extension

````markdown
[Encoded](./note%2Emd)
````
