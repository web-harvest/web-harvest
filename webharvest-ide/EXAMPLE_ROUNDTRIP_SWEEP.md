# XML Example Round-Trip Sweep

The `npm run sweep:examples` command checks whether the Visual Designer's XML parser/generator preserves the **supported workflow structure** of the IDE's bundled XML examples.

It is not a byte-for-byte XML comparison and it is not proof that the Visual Designer preserves every configuration-level setting.

## Comparison contract

The comparison is structural and intentionally ignores representation-only differences:

- XML declaration and formatting whitespace between elements;
- XML comments;
- CDATA versus equivalent text nodes;
- attribute ordering;
- Visual Designer-only `data-width` and `data-height` attributes.

It preserves and compares element order, expanded element names (including namespace URI), non-root attributes, and text values. Whitespace inside meaningful text content is not collapsed.

The generated `<config>` wrapper uses the same canonical WebHarvest namespace as `VisualDesigner.generateXML()`.

## Interleaved text and child elements

The Visual Designer stores optional text/CDATA as a single `body` value emitted **before** child elements. XML that places non-whitespace text or CDATA **after** element children, or **between** element children, cannot be preserved faithfully. The sweep detects this pattern in each example and reports the affected element local names separately; it does not treat that limitation as a structural mismatch.

## Unsupported root configuration metadata

The Visual Designer currently models workflow nodes, not arbitrary attributes on the outer `<config>` element. Non-namespace attributes on the outer `<config>` element are therefore reported as **unsupported**, excluded from the workflow-structure comparison, and never described as preserved. Namespace declarations are not treated as configuration metadata; their expanded namespace URIs are compared on the elements and attributes that use them.

The current bundled fixture inventory contains 26 XML examples. All 26 use the canonical WebHarvest namespace; 17 declare a root-level `charset` attribute. The current Visual Designer export writes a UTF-8 XML declaration and canonical namespace, but does not retain the input root-level `charset` attribute.

A result with unsupported root attributes is not a full-configuration round-trip pass. It means only that the supported workflow structure matched. The sweep reports these files separately so that the limitation remains visible.

## Results

- **PASS** — supported workflow structure matches and no unsupported root attributes were found.
- **UNSUPPORTED ROOT METADATA** — supported workflow structure matches, but one or more root attributes are not represented by the Visual Designer model.
- **INTERLEAVED TEXT/ELEMENTS** — the example uses text/CDATA interleaved with child elements that the node model cannot round-trip; supported structure is compared without failing the command.
- **STRUCTURAL MISMATCH** — a supported workflow structure difference remains; the sweep reports the first differing structural path and exits non-zero.

Legacy parser conversions are reported as warnings. Any resulting structural difference remains visible as a mismatch; it is not silently suppressed.

## Scope

This diagnostic does not redefine backend XML semantics, change bundled fixtures, or claim that arbitrary root-level settings can be edited and round-tripped by the Visual Designer. Extending the Visual Designer model to preserve configuration-level metadata requires a separate product/API change and regression coverage.
