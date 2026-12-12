import test from 'node:test';
import assert from 'node:assert/strict';
import {
  applyLibraryEdit,
  applyPendingLibraryChanges,
  hasLibraryEntry,
  visibleCatalogGames,
} from '../../docs/app/js/library-state.js';

const completed = {
  gameId: 42,
  status: 'completed',
  rating: 10,
  note: 'Completed',
  favorite: true,
  completedOn: ['PlayStation'],
  updatedAt: '2026-12-01T12:00:00Z',
};

test('partial edits preserve fields that were not changed', () => {
  const next = applyLibraryEdit(completed, 42, { note: 'Edited offline' }, '2026-12-12T10:00:00Z');
  assert.equal(next.status, 'completed');
  assert.equal(next.rating, 10);
  assert.equal(next.favorite, true);
  assert.deepEqual(next.completedOn, ['PlayStation']);
  assert.equal(next.note, 'Edited offline');
});

test('changing away from completed clears completed platforms', () => {
  const next = applyLibraryEdit(completed, 42, { status: 'playing' }, '2026-12-12T10:00:00Z');
  assert.equal(next.status, 'playing');
  assert.deepEqual(next.completedOn, []);
});

test('clearing the last library field removes the entry', () => {
  const minimal = { gameId: 9, status: 'backlog', rating: null, note: null, favorite: false };
  const next = applyLibraryEdit(minimal, 9, {
    status: null, rating: null, note: null, favorite: false,
  });
  assert.equal(next, null);
  assert.equal(hasLibraryEntry({ status: null, rating: 8, note: null, favorite: false }), true);
  assert.equal(hasLibraryEntry({ status: null, rating: null, note: null, favorite: false }), false);
});

test('pending changes replay in order and preserve independent fields', () => {
  const pending = [
    { gameId: 42, fields: { note: 'Saved offline' }, updatedAt: 100, deleted: false },
    { gameId: 42, fields: { rating: 8 }, updatedAt: 200, deleted: false },
  ];
  const merged = applyPendingLibraryChanges([completed], pending);
  assert.equal(merged.length, 1);
  assert.equal(merged[0].note, 'Saved offline');
  assert.equal(merged[0].rating, 8);
  assert.equal(merged[0].status, 'completed');
});

test('a queued delete is not resurrected by an older server snapshot', () => {
  const result = applyPendingLibraryChanges([completed], [
    { gameId: 42, fields: {}, updatedAt: 500, deleted: true },
  ]);
  assert.deepEqual(result, []);
});

test('an edit after a delete recreates the entry with the new data', () => {
  const result = applyPendingLibraryChanges([completed], [
    { gameId: 42, fields: {}, updatedAt: 100, deleted: true },
    { gameId: 42, fields: { status: 'backlog' }, updatedAt: 200, deleted: false },
  ]);
  assert.equal(result.length, 1);
  assert.equal(result[0].status, 'backlog');
  assert.equal(result[0].completedOn, undefined);
});

test('hide-added filters status entries but keeps unrated favourite-only records', () => {
  const games = [{ id: 1 }, { id: 2 }, { id: 3 }];
  const library = new Map([
    [1, { gameId: 1, status: 'completed' }],
    [2, { gameId: 2, status: null, favorite: true }],
  ]);
  assert.deepEqual(visibleCatalogGames(games, library, true), [{ id: 2 }, { id: 3 }]);
  assert.deepEqual(visibleCatalogGames(games, library, false), games);
});
