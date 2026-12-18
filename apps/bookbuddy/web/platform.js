// Adapters for Readest platform branches that this Android build never enters.
export const getOSPlatform = () => 'android';
export const stripDuplicateMarker = (name) => name;
export const tryNativePrefetchEpub = async () => null;
function unsupported() {
  throw Error('Unsupported file or incorrect extension');
}
export {
  unsupported as makeMarkdownBook,
  unsupported as makeHtmlBook,
  unsupported as TxtToEpubConverter,
  unsupported as installPDFImageShrink,
  unsupported as makePDF,
  unsupported as trackWidePages,
  unsupported as measureWidePages,
};
