# Documentation site - style and structure standard

This file is the contract for every page in `docs/`. Writers follow it, reviewers measure against it, and the page gate
checks what a script can check. The commands are in [README.md](README.md).

**The reader.** A Java developer who wants a program with a screen of its own in the terminal: a tool with lists, text
fields, and keys, or a command-line tool with more than plain output. They know Java, but nothing about raw mode, escape sequences, or
event loops. They arrive with one question, scan, and leave when it is answered.

| Mark | Meaning |
| --- | --- |
| `[gate]` | A script checks it. A violation fails the page. |
| `[warn]` | A script reports it. The writer or reviewer decides. |
| no mark | A reviewer checks it. |

If two rules collide, the higher one in this order wins: true, useful, complete for the task, short, uniform.

---

## 1. Principles

1. **Answer first.** The first screen holds what the reader came for: the code, the table, the message. Background comes later.
2. **Start with the screen, not with types.** Say what the user of the program sees and which key they press, then show the code for it.
3. **One page, one question.** Every page is an entry page: it can be finished without following a link.
4. **Real terminals differ.** Say what happens in a small window, with a wide character, with input that is pasted, and when the
   program fails. Every task page ends with a check that the reader can perform: a key and what the screen shows then, or a test that
   passes. "No exception" is no check.
5. **One home per fact.** One page explains a fact fully; every other page says at most one sentence and links there. The
   API documentation owns signatures.

---

## 2. Truth

1. Every sample is compiled, and every output shown comes from a test that asserts it.
2. Every statement about behavior can be pointed to a line of code, a test, or a run. The API documentation is not proof.
3. Never name a class, method, option, property, message, or exception that does not exist.
4. The site describes the released version in `%version%` as it is specified. It does not describe defects, does not
   warn about them, shows no workaround, and names no issue number. Report a defect in the issue tracker instead.
5. State only what is certain. If an outcome is specified only in part, write the certain part: "the value is not
   overwritten".
6. A design limit is not a defect. State it openly where the reader would expect otherwise:
   - A program draws the whole screen each time. The event loop writes only the difference.
   - One thread owns the state. Work that waits belongs into the background.
   - Raw mode delivers Ctrl+C as a key press. The program decides what it does.
   - `Terminal.open()` needs a real terminal. It refuses redirected input or output.
   - An event loop runs one program once.
7. State what is lost where it can happen, on the page itself and not behind a link: text cut off at the edge of the window, output
   that another thread prints over the screen, work that was still running when the program quit.
8. Say what happens to input that is too long, incomplete, unknown, or unexpected, and quote the message where one is printed.
9. Name the thread wherever it matters: which thread runs the code, and which methods other threads can call.
10. Give advice only with a consequence you can show. "Always keep `update` short" is padding: say that no key is handled while it
    runs.
11. No figures about speed, and no comparison with other libraries.
12. A security weakness never goes on a page, into a sample, or into a public issue. `SECURITY.md` says where it goes.

---

## 3. Structure of the site

`PAGES.tsv` lists every page with its section, file, kind, and title, and the table of contents is generated from it. A section is a
folder with one hub (order 0). Sections appear in the order of the file. A page's title in the topic is the title in `PAGES.tsv`.

**Order of ideas.** A page uses only ideas of its own step or an earlier one. A later idea gets one plain sentence or a link.

| Step | The reader's question | Idea |
| --- | --- | --- |
| 1 | How do I get a screen and react to a key? | `Terminal`, `EventLoop`, `Program`, message, `ScreenBuffer` |
| 2 | How do I load something without freezing the screen? | `Cmd`, background work, timer |
| 3 | How do I build a screen from parts? | widget, layout, theme |
| 4 | How do I put a dialog on top? | view, view stack, key binding, focus |
| 5 | How do I run the same actions from the shell? | command, option, completion, help |
| 6 | How do I know that it works? | a test without a terminal |
| 7 | It looks wrong in one terminal. Why? | text width, colors, capabilities, escape sequences |
| 8 | I need less than the whole framework. | raw mode, `RawByteChannel`, `InputDecoder` |

---

## 4. Words

One word per thing, no synonym for variety. `[warn]`

| Word | Means | Not |
| --- | --- | --- |
| program | the reader's object that the event loop runs, a `Program` | app, model |
| event loop | what reads input, calls the program, and writes the screen | main loop |
| message | what the program receives in `update`: a key, a result, a tick, a `Msg` | event, unless `InputEvent` is meant |
| effect | what `update` returns for the event loop to do, a `Cmd` | command |
| command | a named action with options, run from the shell or typed into the program, a `Command` | subcommand |
| screen | the cells of the terminal window that the program draws | canvas |
| render | draw the whole screen from the state | redraw, repaint |
| view | one layer with its own keys and drawing, a `View` | window, page |
| dialog | a view on top of another that takes all keys | popup |
| widget | a ready-made part of a screen, such as `ListWidget` | control, component |
| key press | one key that arrives, a `KeyEvent` | keystroke |
| key binding | a key and what it does | hotkey, shortcut |
| text field | a widget to type one text, `TextInput` | textbox |
| option, positional argument | the two kinds of arguments of a command | parameter |

- **Introduce a term** by the situation on the screen, then what the reader does, then the name. "The question must take all keys
  until it is answered. Push it on top of the list. That is a dialog."
- Put the reader's words and ours together once, in the lead: "Show a popup, called a dialog here." Search finds both.
- **One story:** `Tasks`, a task list in the terminal. The user adds a task, marks it as done, and confirms before one is deleted.
  A spinner turns while the file loads. The commands `add`, `done`, and `list` work from the shell and inside the program. Another
  domain only where the task needs it. No games.

---

## 5. Page kinds

Leave out a part that has nothing true and specific to say. A heading that exists only because the kind has one is a fault.
Two pages of one kind can look different.

| Kind | Title form | Prose words | Payload | starts within |
| --- | --- | --- | --- | --- |
| `hub` | the section | up to 150 | cards | 40 words |
| `quickstart` | what runs | 250 - 600 | code, comparison | 100 words |
| `tutorial` | what gets built | 300 - 1,300 | code, comparison, procedure | 100 words |
| `howto` | imperative verb phrase | 200 - 900 | code, comparison, procedure | 150 words |
| `concept` | noun phrase or question | 400 - 1,400 | table, code, comparison | 200 words |
| `reference` | the thing listed | 40 per entry | table, definition list | 60 words |
| `troubleshooting` | the area | 150 per symptom | first symptom | 60 words |
| `example` | the example | 400 - 1,000 | code, file table | 150 words |
| `upgrade` | from which to which version | 200 - 1,400 | code, table | 150 words |

More words than the upper bound: split the page `[gate]`. Fewer than the lower bound: check whether something is missing;
do not pad `[warn]`. Code, tables, and cards do not count.

### 5.1 Hub

- One sentence says what the section is good for. Cards name the reader's situations, not our classes.
- No fact that exists nowhere else: search engines do not see the cards.
- At most 14 cards; the spotlight has exactly two `[gate]`.

### 5.2 Quickstart

- One complete file with imports and `main`, the exact screen, and one deliberate surprise: Ctrl+C is a key press like any other.
- No alternatives, options, or reasons.

### 5.3 Tutorial

- One program grows from part to part. The reader sees the screen after every step. No choices.
- Each part starts from code that compiles and ends with it. The complete code stands at the end, collapsed.
- A step group is named after its purpose ("Ask before deleting"), not "Step 3".
- One "next" link `[gate]`.

### 5.4 How-to

- First screen: what the user of the program sees, and the code for it. The title names the task in the reader's words.
- One recommended way. Another way only with the condition that makes it better.
- The edge behavior of this operation: too long, empty, too small a window, pasted, already closed. Show the result for the case that
  matters.
- Ends with a check: a key and the screen after it, a line of output, or a test.
- A `<procedure>` only if the reader performs several actions in order.

> **Bad:** every constructor of a widget and no recommendation.
> **Good:** "Ask before a task is deleted." The dialog as a complete view. "Every key goes to the dialog until it closes."

### 5.5 Concept

- Answers one "why does it behave like this" that changes a decision. No decision, no page.
- Prediction test: after reading, the reader can tell what happens to a given key press in a given state.
- Uses the task list, and compares the two things readers confuse.

> **Bad:** "Views provide a powerful, expressive way to structure an application."
> **Good:** "The dialog lies on top of the list. The user presses Delete again, and the list does not see it." Then a table with both
> views and what each key does in them.

### 5.6 Reference

- Exists where the API documentation is a bad tool: comparing all keys, options, defaults, or widgets.
- Columns hold what differs and what surprises, not the signature. Complete, or it says what is left out.

> **Bad:** `putString` - "Puts a string." **Good:** what it returns, and what happens to text that does not fit into the row.

### 5.7 Troubleshooting

- The heading is the message as printed or what the reader observes. "The screen stays empty" comes first.
- Per symptom: cause, a check that separates the causes, the correction. Likely causes first. A cause without a check is a guess.
- An exception message stands in the heading as it is printed, because readers search for it.

### 5.8 Upgrade

- First line: who must act. Then the changes, the most frequent first: how the reader notices it, before, after.

---

## 6. Every paragraph

Apply these tests. A sentence that fails is deleted or made specific.

1. **Swap.** Put another library's name in. Still true? Then it says nothing about ours.
2. **Deletion.** Remove it. Nobody notices? Leave it out.
3. **Opposite.** Would anybody claim the opposite of "robust" or "flexible"? No? Then it is empty.
4. **Question.** Which question does it answer?
5. **Source.** Which line of code or test makes it true?

| Reads as machine-written | Do instead |
| --- | --- |
| the same outline on every page | an outline from the reader's questions |
| "Overview", "Summary", "Best practices", "Next steps" as headings `[gate]` | stop after the last useful sentence |
| powerful, flexible, comprehensive, seamless | what happens to which input |
| a heading every few lines | a heading only where a reader would jump to |
| every variant listed | one way, and when it is wrong |
| a definition by synonyms | situation, action, name |
| a diagram as decoration | a table, or the screen before and after |
| bullets with "**Term:** description" `[gate]` | sentences, or a definition list |
| groups of three, "not X but Y" | say it once, directly |

Write like a colleague who explains it at the desk. Do not over-correct: no forced variety, no hunt for punctuation.

---

## 7. Anatomy of a page

1. **Lead:** 1 to 3 sentences, at most 50 words, before any heading, list, or box `[gate]`. It answers the title. It never
   announces the page ("This page describes ...") `[gate]`.
2. **Payload** (section 5), then the body in chapters.
3. **Closing:** at most one `<seealso>` with 1 to 5 links that the body does not have `[gate]`. Only pages the reader needs
   next; no link for completeness, none to the glossary. Without such a page, leave it out. Install, quickstart, and
   tutorial pages have exactly one link in the category `next`, first `[gate]`. No closing summary.

| Density | Limit | Mark |
| --- | --- | --- |
| Sentence | 25 words; page median 15 | `[gate]`, `[warn]` |
| Paragraph | 4 sentences, 80 words | `[gate]` |
| Paragraphs in a row | 3; one-sentence paragraphs 2 | `[gate]` |
| Prose directly under one heading | 300 words; aim for 80 to 200 | `[gate]` |
| Code on quickstart, tutorial, how-to, and example pages | one block per 300 words | `[gate]` |
| Every list, table, code block, or comparison | follows a `<p>` that says what it shows | `[gate]` |
| Two lists, tables, or boxes in a row | need a paragraph between them | `[gate]` |
| A chapter | has a sentence of its own, not only a block | `[gate]` |
| Concept page | 40 % of the words in paragraphs | `[gate]` |
| Bold | 5 words per run, 10 % of the prose, never a whole sentence | `[gate]` |

---

## 8. Wording

| Rule | Mark |
| --- | --- |
| "You" and the imperative; not "the user", "developers" | `[warn]` |
| No we, our, us, I, let's | `[gate]` |
| Present tense; no "will", "going to" | `[gate]` |
| Active voice, unless the actor does not matter | `[warn]` |
| No simply, just, easy, obviously, clearly, of course, basically, actually, very, really, quite, please, note that, in order to | `[gate]` |
| No currently, now, recently, soon, "in a future release" | `[gate]` |
| No e.g., i.e., etc., via, vs. | `[gate]` |
| No contractions: "do not" | `[gate]` |
| "must" is required, "can" is possible, "might" is uncertain; never "may" | `[gate]` |
| No "this page", "in this section", "as mentioned", "above", "below" | `[gate]` |
| Start from the reader, not "Aether TUI allows you to" | `[warn]` |
| Acronyms spelled out at first use unless listed in `words/acronyms.txt` | `[gate]` |
| No exclamation marks, emoji, idioms, jokes | `[gate]` |
| US spelling: behavior, color, serialize | `[gate]` |

Code font is exempt from these checks. **Headings:** sentence case, at most 60 characters and 9 words, unique on the page, no
link, no end punctuation except "?" `[gate]`. The first words carry the topic: not "How to", "Using", "Understanding" `[warn]`.
Two chapter levels; a chapter has no single sub-chapter, and text stands before the first one `[gate]`. Read alone, the headings
tell what the page answers. Troubleshooting headings are literal: up to 110 characters, any case and punctuation.

**Never on a page:** notes to other writers, "not available yet", TODO, plans, working documents, issue numbers `[gate]`.

---

## 9. Data and code

### 9.1 Where it comes from

Java, JSON, and longer code are never typed into a page `[gate]`. They come from the test sources of
`aether-tui-examples`, package `de.splatgames.aether.tui.examples.docs`:

| Source, below `aether-tui-examples/src/test` | In the page |
| --- | --- |
| `java/de/splatgames/aether/tui/examples/docs/**`: lines between `// @start region="open-a-dialog-view"` and `// @end` | `src="regions/open-a-dialog-view.java"` |
| `resources/de/splatgames/aether/tui/examples/docs/**`, any file, such as `tasks/screen.txt` | `src="samples/tasks/screen.txt"` |

- Region ids are unique over all files, without regard to case; letters, digits, and dashes; no nesting. Start them with
  the name of the page. In YAML, properties, and shell files the marker is `# @start region="..."`, in `.gradle` and
  `.kts` files `// @start region="..."`, in XML `<!-- @start region="..." -->`.
- `extract-snippets.py` copies them into `docs/codeSnippets/`. Never edit there.
- A test runs the sample and asserts the result. A screen or printed output is a data file
  (`screen.txt`) that a test compares. Spaces at the end of a row and empty rows at the end of a screen are left out.
- The samples do not carry the nullness annotations, `final` parameters, and `this.` of the library: they are code of a reader.
- Samples pass Checkstyle, which also reads test sources: ASCII only, lines up to 120 characters, braces everywhere, no star
  imports, no unused imports. No license header, and no `module-info.java`.
- Up to 15 lines of shell, console, XML, Kotlin, Groovy, YAML, properties, or plain text may be typed, for example
  a command, a dependency, or an error message.

### 9.2 Comparisons

Always `<compare type="top-bottom">` with two blocks `[gate]`. The titles say what the reader sees: `At the start` and `After
Space`, `In a wide window` and `In a narrow window`, or `Before` and `After`.

- The same screen on both sides, and only the relevant part differs.
- The output is what the test asserts. Do not tidy it. Times, paths, and thread names that change from run to run do not belong in a
  sample's output.

### 9.3 Code

| Page | Shows |
| --- | --- |
| Quickstart | one complete file |
| Tutorial | the part that changes, and the complete state at the end |
| How-to | the complete view, method, or command; say where it goes and what it assumes ("`tasks` is the list from the program") |
| Concept | the smallest region that shows the behavior, with input and output |
| Reference | at most one line per entry |

- One sample shows one pattern with all its parts, never a lone call without context.
- Readers copy samples into production. The terminal and the event loop are closed in every case, no
  `update` or `render` waits for something, and a failure of background work reaches the screen. No swallowed exception.
- After a sample, say what to notice, at most three points. Do not retell the code.
- Every block has a `lang`: `java json yaml toml xml properties kotlin groovy shell console plantuml`, or `plain text` (`plain` is
  unknown to the builder) `[gate]`.
- At most 30 lines on how-to, concept, and reference pages, 70 on the others; longer blocks are `collapsible="true"` with
  a `collapsed-title` `[gate]`.
- Lines up to 80 characters fit the column, 75 inside a procedure step `[warn]`; 100 is the limit, except for printed output `[gate]`.
- No `...`, no line numbers, no `$ ` or `> ` typed into the code (use `prompt="$"`) `[gate]`. No foo, bar, MyClass `[gate]`.
- Versions and coordinates are variables: `%version%`, `%java%`, `%group%:%widgets%` `[gate]`. Inside a code block they work only with
  `ignore-vars="false"`.
- Code font is for identifiers, file names, and values, never for emphasis.

---

## 10. Blocks

**Lists.** 2 to 7 items, two levels, at most two sentences per item `[gate]`. All items are sentences with a period or all
fragments without `[warn]`. Numbers only for a sequence. Term and description pairs are a `<deflist>` `[gate]`.

**Procedures.** For actions the reader performs. 2 to 10 steps, one action each, at most 60 words and one sample per step
`[gate]`; each starts with an imperative `[warn]`. A step that can fail says how to see that it worked.

**Tables.** For things with two or more attributes. A header row; a unique first column; no empty, merged, or multi-paragraph
cell; at most 5 columns `[gate]`. No paragraph repeats the table.
*Width:* cells wrap at spaces, inline code only at hyphens. Keep cells to a few words and inline code under 30 characters;
aim for two or three columns. With five or more, or with long code in several columns, the table scrolls.
Longer explanations belong in a `<deflist>`.

**Boxes.** `<warning>` for security, lost data, and actions that cannot be undone. `<note>` for a condition that some readers need.
`<tip>` rarely. At most one per chapter and three per page, two sentences, 50 words, no block inside, never first on the page
or directly under a heading `[gate]`. A warning stands before the step it applies to. Most boxes are ordinary sentences.

**Links.** The text names the content: "what happens to work that is still running". Never "here" or "more". Each target once in the
body, one link per sentence, two per paragraph, 15 per page; none in headings `[gate]`. Table cells of reference pages do not
count. No link carries a step the reader needs. A page that uses library types links its entry points, at most five, to the API
documentation.

**Tooltips.** At the first use of a glossary term that the page does not explain itself. At most one per term, two in the lead.

**Diagrams.** Only if all three hold: it shows order, containment, or a decision; the reader must hold more than three parts at
once; the code or a table does not already show it. PlantUML only, at most 12 nodes, labels up to 4 words, no colors
`[gate]`. The text carries the same information. *Width:* a wide diagram shrinks to the column and becomes hard to read. A
left-to-right chain fits with about 60 characters of box and label text; use short names, or draw it from top to bottom.

**Images.** `alt` with 40 to 150 characters `[gate]`, and a second file `NAME_dark.svg`. Code and terminal output are text, not pictures.

---

## 11. Markup

### 11.1 The page

The topic `id` equals the file name. File names are unique over all folders. `[gate]`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE topic SYSTEM "https://resources.jetbrains.com/writerside/1.0/xhtml-entities.dtd">
<topic xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xsi:noNamespaceSchemaLocation="https://resources.jetbrains.com/writerside/1.0/topic.v2.xsd"
       id="open-a-dialog" title="Open a dialog">
    <link-summary id="summary">One sentence, 70 to 160 characters, that says what the reader gets here.</link-summary>
    <web-summary rel="summary"/>

    <p>Lead.</p>

    <p>The dialog is a view of its own:</p>
    <code-block lang="java" src="regions/open-a-dialog-view.java"/>

    <chapter title="Check the screen" id="check-the-screen">
        <p>Press Delete, and the question appears over the list:</p>
        <compare type="top-bottom" first-title="Before" second-title="After Delete">
            <code-block lang="plain text" src="samples/dialog/before.txt"/>
            <code-block lang="plain text" src="samples/dialog/after.txt"/>
        </compare>
    </chapter>

    <seealso>
        <category ref="tasks">
            <a href="take-keys-in-a-view.topic"/>
        </category>
    </seealso>
</topic>
```

The summary is one plain sentence without `&`, `<`, `>`, or variables, and no other page has it `[gate]`. It appears in search
results. Hubs take their `<web-summary>` the same way.

### 11.2 Elements

| Need | Element |
| --- | --- |
| Section of a page | `<chapter title="..." id="...">` |
| Code in a heading | `<chapter id="..."><title>Read <code>Msg</code></title>` |
| Steps | `<procedure title="..." id="..."><step><p>...</p></step>` |
| Terms | `<deflist type="medium"><def title="..." id="..."><p>...</p></def>`; code terms with a `<title>` child |
| Table | `<table><tr><td>...</td></tr>`; the first row is the header |
| List | `<list><li><p>...</p></li></list>`; `type="decimal"` for a sequence |
| Two results side by side | `<compare type="top-bottom" first-title="..." second-title="...">` |
| Alternatives | `<tabs group="build-tool">` with `<tab title="Maven" group-key="maven">`, then `Gradle`, `gradle` |
| Operating systems | `<tabs group="os">` with `<tab title="Linux and macOS" group-key="unix">`, then `Windows`, `windows` |
| Optional depth | `collapsible="true"` on a chapter or code block; never hide a step, a warning, or a loss |
| Link to a page | `<a href="open-a-dialog.topic">text</a>`: the bare file name, no folder, no `.html`; empty takes the page title |
| Link to a chapter | `<a href="open-a-dialog.topic" anchor="keys-under-a-dialog">text</a>` |
| Link to a class | `<a href="%api%/de/splatgames/aether/tui/core/Program.html"><code>Program</code></a>` |
| Glossary term | `<tooltip term="view">view</tooltip>`, spelled as in `docs/cfg/glossary.xml` |
| Files, buttons | `<path>pom.xml</path>`, `<control>Run</control>` |
| Boxes | `<note><p>...</p></note>`, `<tip>`, `<warning>` |
| Shared text | `<include from="lib.topic" element-id="add-dependencies"/>` |
| Closing links | `<seealso><category ref="next">`; categories `next`, `concepts`, `tasks`, `reference`, `api` |

Variables: `%product% %version% %group% %bom% %terminal% %engine% %api-module% %widgets% %junit% %java% %maven% %api%`. `%api%` is the address
of the API documentation; the module `aether-tui-api` is `%api-module%`.

Tab groups are only `build-tool` and `os`, spelled as shown: the site remembers the choice across pages `[gate]`.

### 11.3 A hub

```xml
<section-starting-page>
    <title>Build an application</title>
    <description>One sentence.</description>
    <spotlight>
        <a href="open-a-dialog.topic" type="start" summary="What the reader gets.">Open a dialog</a>
        <a href="how-the-event-loop-works.topic" type="learn" summary="What the reader gets."/>
    </spotlight>
    <primary>
        <title>Screens</title>
        <a href="place-parts-on-the-screen.topic" summary="What the reader gets."/>
    </primary>
    <misc>
        <links narrow="true">
            <group><title>Widgets</title><a href="..." summary="..."/><a href="..." summary="..."/></group>
        </links>
    </misc>
</section-starting-page>
```

Nothing else stands beside it except the summaries. Icons for `type`: `start learn tools data development documents idea install
integration key library search server settings check-list experiment`.

### 11.4 Traps of the builder

The builder says nothing about most of these; the page gate does.

| Mistake | What the reader gets |
| --- | --- |
| an element that does not exist: `<strong>`, `<ul>`, `<h2>`, `<quote>`, a typo | the element *and its text* are gone |
| an attribute that does not exist: `emphasize-lines`, `caption`, `title-before` | it is ignored |
| a chapter, procedure, or `def` without `id` | links to it break with the next build |
| an `id` inside a snippet of `lib.topic` | duplicate ids where it is included twice |
| `<` typed in text: `List<T>` | the text is gone; write `List&lt;T&gt;` |
| XML or generics in a typed code block without `<![CDATA[...]]>` | parts of the code are gone |
| a block inside a `<p>` | an error; blocks stand beside a `<p>` |
| malformed XML | "topic does not exist" at every link to the page |
| PlantUML other than activity or sequence without `!pragma layout smetana` | an error picture in the page |
| Mermaid, D2, `<math>` | nothing, or a build error |
| `<shortcut>`, an image without `_dark` pair | a build warning, which fails the site build |
| a comparison without exactly two code blocks | an error |

Not used: `<br>`, `<format>`, `<inline-frame>`, `<video>`, `<api-doc>`, `<tldr>`, remote images, `include-lines`,
`include-symbol`, Markdown topics.

### 11.5 Exceptions

A `[gate]` rule can be wrong for one block. Put the reason directly before the block. Markup, code source, and
planning rules cannot be suppressed.

```xml
<!-- gate: allow sentence-length - the sentence quotes the message as it is printed -->
```

---

## 12. Review

A page is done when the gate is clean and both reviews are closed.

1. **Gate.** No review before it is green.
2. **Truth review.** Reads the code first, then the page. Tries to break it: input that is too long, incomplete, or
   unknown, a window that is too small, a call from another thread, work that never ends. Questions 1 to 5.
3. **Reader review.** Gets the page and the reader's situation, not the writer's notes. Questions 6 to 19. Performs quickstart,
   tutorial, and how-to pages from an empty directory, typing only what the page says, and logs every guess.
4. **Findings only.** Location, quote, violated question, consequence for the reader, replacement text. No score, no praise. A
   request to *add* text names the reader's question that stays open.
5. **One fixer** decides each finding: fix, or decline with a reason. A truth finding is declined only with a run.
6. **Second review** only for a "no" on questions 1 to 5 or 7.
7. **Section pass.** One reader reads all pages of a section in order: contradictions, repeats, same openings, same outline.

Answer yes, no, or not applicable. A "no" needs a quote. **!** blocks the page.

| # | Question |
| --- | --- |
| 1 **!** | Is every sample from a compiled source, and is every output asserted? |
| 2 **!** | Can each statement about behavior be pointed to code, a test, or a run? |
| 3 **!** | Does every class, method, option, and exception exist in this release? |
| 4 **!** | Does every sample give the terminal back, and is each loss stated where it can happen? |
| 5 | Does it say what happens to input that is too long, unknown, or does not fit, and on which thread? |
| 6 | Can you write the reader's question in one sentence, and does the first screen answer it? |
| 7 | Can the reader finish with this page alone? |
| 8 | Does a task page end with a check that the reader can perform? |
| 9 | Is exactly one way recommended? |
| 10 | Is each term introduced by a situation, before or with its name? |
| 11 | Do later ideas (section 3) stay off the page or get one plain sentence? |
| 12 | Is it clear what the user of the program sees and presses? |
| 13 | Is it clear where each fragment goes and what it assumes? |
| 14 | Would you accept the sample in production code? |
| 15 | Does each diagram meet the three conditions? |
| 16 | Does every paragraph pass the tests of section 6? |
| 17 | Is no part there only because the kind has one? |
| 18 | Do the headings alone tell what the page answers? |
| 19 | Is no fact explained at length on a second page? |

**Prediction test** for concept pages: the truth reviewer prepares three inputs, the reader reviewer predicts the results from the
page alone, then the inputs are run. A wrong prediction is a finding.
