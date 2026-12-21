// Arahkan `import ... from 'cloudflare:workers'` ke pengganti lokal, supaya src/ dipakai tanpa diubah.
export function resolve(specifier, context, next) {
  if (specifier === 'cloudflare:workers') return { url: new URL('./cf-workers.js', import.meta.url).href, shortCircuit: true };
  return next(specifier, context);
}
