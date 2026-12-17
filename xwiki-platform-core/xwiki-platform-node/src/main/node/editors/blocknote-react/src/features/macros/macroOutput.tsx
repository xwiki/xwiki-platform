/**
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
import { useMacroOutput } from "./macroOutputCache";
import { applyXWikiParameters } from "../../blocknote/parameters";
import { Fragment, createContext, createElement, useContext } from "react";
import type { MacroCall } from "../../misc/macroInvocation";
import type { MacroOutputCache } from "./macroOutputCache";
import type { CSSProperties, ReactNode } from "react";

/**
 * A node in a server-rendered macro output tree: a BlockNote-shaped block/inline node, or a bare inline string.
 */
type OutputNode = RawNode | string;

/** A raw (JSON) BlockNote node, kept loosely typed since macro output freely mixes block and inline shapes. */
type RawNode = {
  type?: string;
  props?: Record<string, unknown>;
  children?: OutputNode[];
  content?: unknown;
  text?: string;
  styles?: Record<string, unknown>;
  href?: string;
  name?: string;
};

/**
 * What the rendering of a macro output needs, besides the rendered nodes.
 */
type RenderContext = {
  /**
   * The rendered macro call, whose parameters and content replace the `xwikiEditable` markers.
   */
  readonly call: MacroCall;

  /**
   * What to draw instead of some of the output nodes (`null` to draw nothing), e.g. the blocks of the editable areas
   * instead of the markers of the parameters edited in place. Only for the rendered macro call, not for the nested
   * ones.
   */
  readonly replacements?: ReadonlyMap<OutputNode, ReactNode>;
};

/**
 * The output of the macro calls of the editor instance, from which the output of the macro calls nested in the
 * parameters or content of the rendered macro call is taken.
 */
const MacroOutputCacheContext = createContext<MacroOutputCache | undefined>(
  undefined,
);

/** Guards against unbounded recursion on pathological data (a macro output referencing itself, corrupt fragments). */
const MAX_NESTING = 100;

/** BlockNote list-item block types, mapped to their HTML list container tag. */
const LIST_TAGS: Record<string, "ul" | "ol"> = {
  bulletListItem: "ul",
  numberedListItem: "ol",
  checkListItem: "ul",
  toggleListItem: "ul",
};

/**
 * Renders a server-rendered macro output (an array of BlockNote-shaped nodes) as React elements. Unlike a plain
 * BlockNote export, the output may freely mix inline content and block-level nodes under a single parent (XWiki
 * groups/DIVs allow this, the BlockNote schema does not) and may embed nested macro calls; React composition handles
 * both naturally. `xwikiEditable` markers are replaced with the matching value from the `call` (a parameter value or
 * the content); a nested `xwikiMacroBlock` / `xwikiInlineMacro` is rendered by this same component against its own
 * call/output, so nesting resolves to any depth. The output of a macro call nested in the parameters or content of the
 * rendered macro call is taken from the given output of the macro calls of the editor instance. Some output nodes can
 * be replaced by something else (see `replacements`), e.g. to draw the editable areas of the macro block.
 */
function MacroOutput({
  nodes,
  call,
  inline,
  outputs,
  replacements,
  depth = 0,
}: {
  readonly nodes: OutputNode[];
  readonly call: MacroCall;
  readonly inline: boolean;
  readonly outputs?: MacroOutputCache;
  readonly replacements?: ReadonlyMap<OutputNode, ReactNode>;
  readonly depth?: number;
}): ReactNode {
  if (depth > MAX_NESTING) {
    return null;
  }
  return (
    <MacroOutputCacheContext.Provider value={outputs}>
      {renderSiblings(nodes, { call, replacements }, inline, depth, "")}
    </MacroOutputCacheContext.Provider>
  );
}

/**
 * Renders a sibling array, grouping consecutive list-item blocks into their list container (`ul`/`ol`/`dl`) and
 * rendering every other node individually. This mirrors how BlockNote stores lists (flat sibling items with nested
 * `children`) while producing valid nested list markup.
 */
function renderSiblings(
  nodes: OutputNode[],
  context: RenderContext,
  inline: boolean,
  depth: number,
  keyPrefix: string,
): ReactNode[] {
  return segmentSiblings(nodes, context.replacements).map((segment, i) => {
    const key = `${keyPrefix}${i}`;
    if (segment.kind === "list") {
      return renderList(
        segment.type,
        segment.items,
        context,
        inline,
        depth,
        key,
      );
    }
    return (
      <Fragment key={key}>
        {segment.kind === "replaced"
          ? segment.replacement
          : renderNode(segment.node, context, inline, depth)}
      </Fragment>
    );
  });
}

/** A run of same-type consecutive list items, a single non-list node, or a replaced node. */
type Segment =
  | { kind: "list"; type: string; items: RawNode[] }
  | { kind: "node"; node: OutputNode }
  | { kind: "replaced"; replacement: ReactNode };

/**
 * Splits a sibling array into segments, merging consecutive same-type list items into a single list segment. A
 * replaced node is a segment of its own, which ends the current list.
 */
function segmentSiblings(
  nodes: OutputNode[],
  replacements?: ReadonlyMap<OutputNode, ReactNode>,
): Segment[] {
  const segments: Segment[] = [];
  for (const node of nodes) {
    const listType = getListType(node);
    const last = segments.at(-1);
    if (replacements?.has(node)) {
      segments.push({ kind: "replaced", replacement: replacements.get(node) });
    } else if (listType && last?.kind === "list" && last.type === listType) {
      // Add to the current list segment.
      last.items.push(node as RawNode);
    } else if (listType) {
      // Start a new list segment.
      segments.push({ kind: "list", type: listType, items: [node as RawNode] });
    } else {
      // Single node segment (not a list).
      segments.push({ kind: "node", node });
    }
  }
  return segments;
}

/** @returns the list-item type of the node if it is one (so a run can be grouped), else undefined. */
function getListType(node: OutputNode): string | undefined {
  if (typeof node === "object" && node.type) {
    if (node.type in LIST_TAGS || node.type === "xwikiDefinitionListItem") {
      return node.type;
    }
  }
  return undefined;
}

/** Renders a run of same-type list items as a `ul`/`ol` (list items) or a `dl` (definition list items). */
function renderList(
  type: string,
  items: RawNode[],
  context: RenderContext,
  inline: boolean,
  depth: number,
  key: string,
): ReactNode {
  if (type === "xwikiDefinitionListItem") {
    return (
      <dl key={key}>
        {items.map((item, i) =>
          renderDefinitionItem(item, context, depth, `${key}.${i}`),
        )}
      </dl>
    );
  }
  const tag = LIST_TAGS[type];
  return createElement(
    tag,
    { key },
    items.map((item, i) => (
      <li key={i}>
        {type === "checkListItem" && (
          <input
            type="checkbox"
            checked={item.props?.checked === true}
            readOnly
          />
        )}
        {renderContent(item.content, context, true, depth, `${key}.${i}`)}
        {item.children?.length
          ? renderSiblings(
              item.children,
              context,
              inline,
              depth + 1,
              `${key}.${i}.`,
            )
          : null}
      </li>
    )),
  );
}

/** Renders a definition-list item as a `dt` (term) or `dd` (definition), with nested items inside the `dd`. */
function renderDefinitionItem(
  item: RawNode,
  context: RenderContext,
  depth: number,
  key: string,
): ReactNode {
  const content = renderContent(item.content, context, true, depth, key);
  if (item.props?.term === true) {
    return <dt key={key}>{content}</dt>;
  }
  return (
    <dd key={key}>
      {content}
      {item.children?.length
        ? renderSiblings(item.children, context, false, depth + 1, `${key}.`)
        : null}
    </dd>
  );
}

/** Renders a single (non-list) node to a React element. */
function renderNode(
  node: OutputNode,
  context: RenderContext,
  inline: boolean,
  depth: number,
): ReactNode {
  if (typeof node === "string") {
    return node;
  }
  switch (node.type) {
    case "xwikiEditable":
      return renderEditable(node, context, inline, depth);
    case "xwikiMacroBlock":
      return <NestedMacro node={node} inline={false} depth={depth} />;
    case "xwikiInlineMacro":
      return <NestedMacro node={node} inline={true} depth={depth} />;
    case "xwikiGroup":
      return (
        <div ref={xwikiParamsRef(node.props?.xwikiParameters)}>
          {renderSiblings(node.children ?? [], context, inline, depth + 1, "")}
        </div>
      );
    case "xwikiRaw":
      return renderRaw(node, inline);
    case "paragraph":
      return (
        <p style={blockStyle(node.props)}>
          {renderContent(node.content, context, true, depth, "")}
        </p>
      );
    case "heading":
      return createElement(
        `h${(node.props?.level as number) ?? 1}`,
        { style: blockStyle(node.props) },
        renderContent(node.content, context, true, depth, ""),
      );
    case "codeBlock":
      return (
        <pre>
          <code>
            {typeof node.content === "string"
              ? node.content
              : renderContent(node.content, context, true, depth, "")}
          </code>
        </pre>
      );
    case "quote":
      return (
        <blockquote style={blockStyle(node.props)}>
          {renderContent(node.content, context, true, depth, "")}
          {node.children?.length
            ? renderSiblings(node.children, context, false, depth + 1, "")
            : null}
        </blockquote>
      );
    case "table":
      return renderTable(node, context, depth);
    case "image":
      return (
        <img
          src={node.props?.url as string | undefined}
          alt={(node.props?.alt as string | undefined) ?? ""}
        />
      );
    case "text":
      return renderText(node);
    case "link":
      return (
        <a href={node.href}>
          {renderContent(node.content, context, true, depth, "") ||
            (node.props?.xwikiGeneratedLabel as string | undefined) ||
            node.href}
        </a>
      );
    default:
      // Unknown node: render its children / content best-effort so nothing is silently dropped.
      if (node.children?.length) {
        return (
          <div>
            {renderSiblings(node.children, context, inline, depth + 1, "")}
          </div>
        );
      }
      return renderContent(node.content, context, inline, depth, "");
  }
}

/** Renders a node's `content` (a string, a single inline node, or an inline-content array). */
function renderContent(
  content: unknown,
  context: RenderContext,
  inline: boolean,
  depth: number,
  keyPrefix: string,
): ReactNode {
  if (content === undefined || content === null) {
    return null;
  }
  if (typeof content === "string") {
    return content;
  }
  const nodes = Array.isArray(content)
    ? (content as OutputNode[])
    : [content as OutputNode];
  return renderSiblings(nodes, context, inline, depth, keyPrefix);
}

/**
 * Replaces an `xwikiEditable` marker with the matching value from the call: a named marker resolves to the parameter
 * value (matched case-insensitively), an unnamed one to the macro content. The value can itself be a fragment holding
 * nested macros / editables, so it is rendered recursively.
 */
function renderEditable(
  node: RawNode,
  context: RenderContext,
  inline: boolean,
  depth: number,
): ReactNode {
  const { call } = context;
  const value = node.name
    ? lookupParameter(call.parameters, node.name)
    : call.content;
  return renderContent(
    editableValue(value, inline),
    context,
    inline,
    depth + 1,
    "",
  );
}

/** Normalizes an editable value into renderable nodes: a string becomes a paragraph (block) or is kept inline. */
function editableValue(value: unknown, inline: boolean): unknown {
  if (typeof value === "string") {
    return inline
      ? value
      : [{ type: "paragraph", props: {}, content: value, children: [] }];
  }
  return value;
}

/**
 * Renders a nested macro call by rendering its own server output against its own call. Only the outermost macro is
 * editable, so nested macros carry no edit affordance or double-click handler; a double-click inside bubbles up to the
 * outermost macro's wrapper. `call` / `output` are read as objects here (nested macro nodes are not JSON-stringified,
 * unlike the top-level macro block props). A macro nested in the output of another macro carries its own output, but a
 * macro nested in the parameters or content of another macro call (i.e. in an `xwikiEditable` value) doesn't, because
 * the macro call is part of the edited content (shared with the other users when editing in realtime) while the macro
 * output is rendered for the current user; its output is retrieved from the output of the macro calls of the editor
 * instance, using its `id` property.
 */
function NestedMacro({
  node,
  inline,
  depth,
}: {
  readonly node: RawNode;
  readonly inline: boolean;
  readonly depth: number;
}): ReactNode {
  const call = (node.props?.call ?? {}) as MacroCall;
  const outputs = useContext(MacroOutputCacheContext);
  const output = useNestedMacroOutput(node, call, outputs);
  const tag = inline ? "span" : "div";
  if (!output.length) {
    return createElement(
      tag,
      { "data-macro-name": call.name },
      `macro:${call.name}`,
    );
  }
  return createElement(
    tag,
    { "data-macro-name": call.name },
    <MacroOutput
      nodes={output}
      call={call}
      inline={inline}
      outputs={outputs}
      depth={depth + 1}
    />,
  );
}

/**
 * @param node - a nested macro node
 * @param call - the nested macro call
 * @param outputs - the output of the macro calls of the editor instance, where the output of a macro nested in the
 *   parameters or content of another macro call is kept
 * @returns the output of the given nested macro, or an empty array if not available; the calling component is
 *   rendered again when a new output is cached for the nested macro
 */
function useNestedMacroOutput(
  node: RawNode,
  call: MacroCall,
  outputs: MacroOutputCache | undefined,
): OutputNode[] {
  // A macro nested in the parameters or content of another macro call (i.e. in an xwikiEditable value) is part of the
  // edited content, which is shared with the other users when editing in realtime, so it doesn't carry its output
  // (rendered for the current user). Its output, if available, is kept with the output of the macro calls of the
  // editor instance, under the macro id.
  const id = node.props?.id;
  const keptOutput = useMacroOutput(
    outputs,
    typeof id === "string" ? id : "",
    JSON.stringify(call),
  );
  // A macro nested in the output of another macro carries its own output, because the whole output of the top-level
  // macro was rendered for the current user and is kept outside the edited content.
  return (node.props?.output ?? keptOutput ?? []) as OutputNode[];
}

/**
 * Renders an `xwikiRaw` node. HTML syntaxes are injected verbatim through a transparent (`display: contents`) wrapper
 * so the raw markup keeps its place in the surrounding flow (matching view mode); other syntaxes are rendered as
 * escaped text in a `pre`.
 */
function renderRaw(node: RawNode, inline: boolean): ReactNode {
  const syntax = (node.props?.syntax as string | undefined) ?? "";
  const text = (node.props?.text as string | undefined) ?? "";
  if (syntax.startsWith("html/")) {
    return createElement(inline ? "span" : "div", {
      style: { display: "contents" },
      dangerouslySetInnerHTML: { __html: text },
    });
  }
  return <pre className="xwiki-raw">{text}</pre>;
}

/** Renders a styled text inline node, applying text styles and any `xwikiParameters` (verbatim) as a span. */
function renderText(node: RawNode): ReactNode {
  const styles = node.styles ?? {};
  const style = textStyle(styles);
  const params = styles.xwikiParameters;
  const content = styles.code ? <code>{node.text}</code> : node.text;
  const hasStyle = Object.values(style).some((value) => value !== undefined);
  if (params != null) {
    return (
      <span ref={xwikiParamsRef(params)} style={hasStyle ? style : undefined}>
        {content}
      </span>
    );
  }
  if (hasStyle || styles.code) {
    return <span style={hasStyle ? style : undefined}>{content}</span>;
  }
  // Zero-wrapper: unstyled text is emitted as a bare string, so it stays a direct child of its parent (view mode).
  return node.text;
}

/** Maps BlockNote text styles to a React style object (undefined values are ignored by React and by {@link renderText}). */
function textStyle(styles: Record<string, unknown>): CSSProperties {
  const decoration = [
    styles.underline ? "underline" : "",
    styles.strikethrough ? "line-through" : "",
  ]
    .filter(Boolean)
    .join(" ");
  return {
    fontWeight: styles.bold ? "bold" : undefined,
    fontStyle: styles.italic ? "italic" : undefined,
    textDecoration: decoration || undefined,
    color: isColor(styles.textColor) ? (styles.textColor as string) : undefined,
    backgroundColor: isColor(styles.backgroundColor)
      ? (styles.backgroundColor as string)
      : undefined,
  };
}

/** Maps a block's default BlockNote props (alignment, colors) to a React style object, or undefined if none apply. */
function blockStyle(
  props: Record<string, unknown> | undefined,
): CSSProperties | undefined {
  const style: CSSProperties = {};
  const alignment = props?.textAlignment;
  if (typeof alignment === "string" && alignment !== "left") {
    style.textAlign = alignment as CSSProperties["textAlign"];
  }
  if (isColor(props?.textColor)) {
    style.color = props!.textColor as string;
  }
  if (isColor(props?.backgroundColor)) {
    style.backgroundColor = props!.backgroundColor as string;
  }
  return Object.keys(style).length ? style : undefined;
}

/** @returns whether the value is a non-default color string worth applying. */
function isColor(value: unknown): boolean {
  return typeof value === "string" && value !== "" && value !== "default";
}

/** Renders a BlockNote table (its `tableContent`) as an HTML table, honoring header rows/columns and cell spans. */
function renderTable(
  node: RawNode,
  context: RenderContext,
  depth: number,
): ReactNode {
  const table = node.content as
    | {
        columnWidths?: (number | null)[];
        headerRows?: number;
        headerCols?: number;
        rows?: { cells: unknown[] }[];
      }
    | undefined;
  const rows = table?.rows ?? [];
  const headerRows = table?.headerRows ?? 0;
  const headerCols = table?.headerCols ?? 0;
  const columnWidths = table?.columnWidths ?? [];
  return (
    <table>
      {columnWidths.some(Boolean) && (
        <colgroup>
          {columnWidths.map((width, i) => (
            <col key={i} style={width ? { width: `${width}px` } : undefined} />
          ))}
        </colgroup>
      )}
      <tbody>
        {rows.map((row, rowIndex) => (
          <tr key={rowIndex}>
            {row.cells.map((cell, colIndex) =>
              renderTableCell(
                cell,
                rowIndex < headerRows || colIndex < headerCols,
                context,
                depth,
                `${rowIndex}.${colIndex}`,
              ),
            )}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/** Renders a single table cell (a string, an inline-content array, or a `tableCell` object with spans) as th/td. */
function renderTableCell(
  cell: unknown,
  header: boolean,
  context: RenderContext,
  depth: number,
  key: string,
): ReactNode {
  const tag = header ? "th" : "td";
  if (
    cell !== null &&
    typeof cell === "object" &&
    !Array.isArray(cell) &&
    (cell as RawNode).type === "tableCell"
  ) {
    const cellNode = cell as RawNode;
    return createElement(
      tag,
      {
        key,
        colSpan: cellNode.props?.colspan as number | undefined,
        rowSpan: cellNode.props?.rowspan as number | undefined,
      },
      renderContent(cellNode.content, context, true, depth, key),
    );
  }
  return createElement(
    tag,
    { key },
    renderContent(cell, context, true, depth, key),
  );
}

/**
 * @returns a React `ref` callback that copies the given `xwikiParameters` (server-provided `class`, `style` and any
 * other attributes) onto the element as HTML attributes, or undefined when there are none. Applying them imperatively
 * (as the DOM does) is what keeps arbitrary attribute names and `style` strings working, which React props cannot
 * express directly.
 */
function xwikiParamsRef(
  params: unknown,
): ((element: HTMLElement | null) => void) | undefined {
  if (params == null) {
    return undefined;
  }
  return (element: HTMLElement | null) => {
    if (element) {
      applyXWikiParameters(element, params);
    }
  };
}

/**
 * Looks up a macro-call parameter value by name, case-insensitively. The `xwikiEditable` marker carries the macro
 * descriptor's (canonical) parameter name, whereas the macro call stores parameters under the case the user actually
 * wrote, so an exact-case lookup would miss (this mirrors the server's case-insensitive matching).
 */
function lookupParameter(
  parameters: MacroCall["parameters"],
  name: string,
): unknown {
  if (name in parameters) {
    return parameters[name];
  }
  const lowerName = name.toLowerCase();
  const key = Object.keys(parameters).find(
    (k) => k.toLowerCase() === lowerName,
  );
  return key === undefined ? undefined : parameters[key];
}

export { MacroOutput };
export type { OutputNode };
