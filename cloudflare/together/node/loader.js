export function resolve(specifier, context, next) {
  if (specifier === 'cloudflare:workers') return { url: new URL('./cf-workers.js', import.meta.url).href, shortCircuit: true };
  return next(specifier, context);
}
