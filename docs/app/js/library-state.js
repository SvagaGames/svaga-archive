/** Pure library-state rules shared by Web and Telegram, kept separate for deterministic tests. */
export function hasLibraryEntry(item) {
  return Boolean(item && (item.status || item.rating != null || item.note || item.favorite));
}

export function applyLibraryEdit(current, gameId, fields, updatedAt = new Date().toISOString()) {
  const base = current || { gameId, status: null, rating: null, note: null, favorite: false, completedOn: [] };
  const next = { ...base, ...fields, gameId, updatedAt };
  if (Object.prototype.hasOwnProperty.call(fields, 'status') && fields.status !== 'completed') {
    next.completedOn = [];
  } else if (Object.prototype.hasOwnProperty.call(fields, 'completedOn')) {
    next.completedOn = Array.isArray(fields.completedOn) ? [...fields.completedOn] : [];
  }
  return hasLibraryEntry(next) ? next : null;
}

export function applyPendingLibraryChanges(items, pending) {
  const library = new Map((items || []).map((item) => [Number(item.gameId), item]));
  for (const change of [...(pending || [])].sort((a, b) => Number(a.updatedAt || 0) - Number(b.updatedAt || 0))) {
    const id = Number(change.gameId);
    if (!Number.isInteger(id) || id <= 0) continue;
    if (change.deleted) {
      library.delete(id);
      continue;
    }
    const current = library.get(id) || null;
    const next = applyLibraryEdit(current, id, change.fields || {}, change.updatedAt || new Date().toISOString());
    if (next) library.set(id, next); else library.delete(id);
  }
  return [...library.values()];
}

export function visibleCatalogGames(games, library, hideAdded) {
  if (!hideAdded) return [...(games || [])];
  return (games || []).filter((game) => library.get(Number(game.id))?.status == null);
}
