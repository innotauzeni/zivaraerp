/**
 * Turns the link a teacher copies from the address bar or a "Share" button into an address that can be shown inside a lesson.
 * Returns the original link when it is already embeddable or unknown, and null when it isn't a valid https link.
 */
export interface EmbedInfo { url: string; provider: string | null; changed: boolean; }

export function toEmbedUrl(raw: string): EmbedInfo | null {
  const input = (raw ?? '').trim();
  // an <iframe> snippet: take its src
  const src = input.match(/<iframe[^>]*\ssrc=["']([^"']+)["']/i)?.[1];
  let link = (src ?? input).replace(/&amp;/g, '&');
  if (/^http:\/\//i.test(link)) link = 'https://' + link.slice(7);
  if (!/^https:\/\/[^\s<>"]+$/i.test(link)) return null;
  let u: URL;
  try { u = new URL(link); } catch { return null; }
  const host = u.hostname.replace(/^www\.|^m\./, '');
  const done = (url: string, provider: string) => ({ url, provider, changed: url !== input });

  if (host === 'youtu.be') return done(`https://www.youtube-nocookie.com/embed/${u.pathname.slice(1)}${start(u)}`, 'YouTube');
  if (host === 'youtube.com' || host === 'youtube-nocookie.com') {
    const id = u.searchParams.get('v') ?? u.pathname.match(/^\/(?:embed|shorts|live)\/([\w-]+)/)?.[1];
    const list = u.searchParams.get('list');
    if (id) return done(`https://www.youtube-nocookie.com/embed/${id}${start(u)}`, 'YouTube');
    if (list) return done(`https://www.youtube-nocookie.com/embed/videoseries?list=${list}`, 'YouTube playlist');
  }
  if (host === 'vimeo.com') { const id = u.pathname.match(/^\/(\d+)/)?.[1]; if (id) return done(`https://player.vimeo.com/video/${id}`, 'Vimeo'); }
  if (host === 'docs.google.com') {
    const m = u.pathname.match(/^\/(presentation|document|spreadsheets|forms)\/d\/(e\/)?([\w-]+)/);
    if (m) {
      const [, kind, pub, id] = m; const p = pub ? 'e/' : '';
      if (kind === 'presentation') return done(`https://docs.google.com/presentation/d/${p}${id}/embed?start=false&loop=false`, 'Google Slides');
      if (kind === 'forms') return done(`https://docs.google.com/forms/d/${p}${id}/viewform?embedded=true`, 'Google Forms');
      if (kind === 'document') return done(`https://docs.google.com/document/d/${p}${id}/preview`, 'Google Docs');
      return done(`https://docs.google.com/spreadsheets/d/${p}${id}/preview`, 'Google Sheets');
    }
  }
  if (host === 'drive.google.com') { const id = u.pathname.match(/\/file\/d\/([\w-]+)/)?.[1] ?? u.searchParams.get('id'); if (id) return done(`https://drive.google.com/file/d/${id}/preview`, 'Google Drive'); }
  if (host === 'canva.com' && /\/design\/[\w-]+\/[\w-]+\//.test(u.pathname)) return done(`https://www.canva.com${u.pathname.replace(/\/(edit|view)\/?$/, '/view')}?embed`, 'Canva');
  if (host === 'h5p.org' && /^\/node\/\d+/.test(u.pathname)) return done(`https://h5p.org/h5p/embed/${u.pathname.split('/')[2]}`, 'H5P');
  if (host.endsWith('h5p.com')) return done(link.includes('/embed') ? link : link.replace(/\/?$/, '/embed'), 'H5P');
  if (host === 'phet.colorado.edu') return done(link, 'PhET simulation');
  if (host === 'geogebra.org') { const id = u.pathname.match(/\/(?:m|classic|calculator|material\/show\/id)\/(\w+)/)?.[1]; if (id) return done(`https://www.geogebra.org/material/iframe/id/${id}`, 'GeoGebra'); }
  if (host === 'padlet.com') return done(link.includes('/embed/') ? link : link.replace('padlet.com/', 'padlet.com/embed/'), 'Padlet');
  if (host === 'loom.com') { const id = u.pathname.match(/\/share\/(\w+)/)?.[1]; if (id) return done(`https://www.loom.com/embed/${id}`, 'Loom'); }
  if (host === 'prezi.com') { const id = u.pathname.match(/^\/(?:p|v|view)\/([\w-]+)/)?.[1]; if (id) return done(`https://prezi.com/p/embed/${id}/`, 'Prezi'); }
  if (host === 'miro.com') { const id = u.pathname.match(/\/board\/([\w=-]+)/)?.[1]; if (id) return done(`https://miro.com/app/live-embed/${id}/`, 'Miro'); }
  if (host === 'wordwall.net') { const id = u.pathname.match(/\/resource\/(\d+)/)?.[1]; if (id) return done(`https://wordwall.net/embed/resource/${id}`, 'Wordwall'); }
  if (host === 'quizlet.com') { const id = u.pathname.match(/^\/(\d+)/)?.[1]; if (id) return done(`https://quizlet.com/${id}/flashcards/embed`, 'Quizlet'); }
  if (host === 'onedrive.live.com' || host.endsWith('sharepoint.com')) return done(link.replace('/redir?', '/embed?'), 'Microsoft Office');
  return { url: link, provider: null, changed: link !== input };
}

function start(u: URL) {
  const t = u.searchParams.get('t') ?? u.searchParams.get('start');
  if (!t) return '';
  const secs = /^\d+$/.test(t) ? +t : (+(t.match(/(\d+)h/)?.[1] ?? 0)) * 3600 + (+(t.match(/(\d+)m/)?.[1] ?? 0)) * 60 + (+(t.match(/(\d+)s/)?.[1] ?? 0));
  return secs ? `?start=${secs}` : '';
}
