// The 24 rounds of Hit, Stay played on The Devil's Plan: Dead Again (S3, Day 6), copied verbatim
// from the Android app's BroadcastReplayTest.kt. Seats are 1-5 clockwise.
//
// Action tokens are "<seat><op>": b<n> bet/raise to n, c call, f fold, h hit, s stay.
// `totals` lists [seat, total] pairs in the Kotlin map's insertion order (the replay fills them in
// that order, so it matters). `firstAsShown`: the captions name this seat first where the
// rotation rule would name the other.

export const SHOW_CHIPS = [45, 40, 44, 44, 48];

const R = (first, limit, bet1, hits, bet2, pot, chips, totals = [], firstAsShown = false) =>
  ({ first, limit, bet1, hits, bet2, pot, chips, totals, firstAsShown });

export const ROUNDS = [
  R(1, 8, '1b3 2f 3f 4c 5b10 1b40 4f 5b44 1c', '1h 5s 1h 1h 1h 1s', '', 96, [0, 39, 43, 40, 99], [[1, 19], [5, 8]]),
  R(2, 9, '2b2 3c 4b30 5f 2f 3f', '', '', 38, [0, 36, 40, 47, 98]),
  R(3, 11, '3b1 4f 5c 2c', '3h 5h 2h 3s 5s 2h 2h 2h 2s', '3b6 5c 2f', 19, [0, 34, 32, 46, 109], [[3, 14], [5, 10]]),
  R(4, 9, '4f 5b5 2f 3f', '', '', 9, [0, 33, 31, 45, 112]),
  R(5, 9, '5b1 2c 3c 4c', '5h 2h 3h 4h 5h 2h 3s 4s 5h 2s 5h 5s', '5f 2f 3b1 4b10 3c', 28, [0, 31, 33, 47, 110], [[3, 8], [4, 8]]),
  R(2, 11, '2b5 3f 4c 5f', '2s 4h 4h 4h 4s', '2b25 4f', 39, [0, 39, 32, 41, 109]),
  R(3, 12, '3f 4b5 5c 2f', '4h 5h 4s 5h 5s', '4b15 5c', 44, [0, 38, 31, 20, 132], [[4, 15], [5, 11]]),
  R(4, 10, '4b1 5c 2f 3b6 4f 5c', '5h 3h 5h 3s 5h 5h 5h 5h 5h 5h 5s', '5f', 17, [0, 37, 41, 18, 125]),
  R(5, 5, '5b4 2f 3b12 4f 5c', '5h 3s 5h 5h 5h 5s', '5b5 3b17 5f', 50, [0, 36, 61, 17, 107]),
  R(2, 12, '2b1 3c 4f 5b6 2c 3c', '2h 3h 5h 2h 3s 5h 2s 5h 5h 5h 5s', '2b29 3c 5f', 80, [0, 0, 105, 16, 100], [[2, 10], [3, 12]]),
  R(3, 10, '3b1 4c 5f', '3h 4h 3h 4h 3h 4h 3h 4s 3h 3h 3s', '3f', 8, [0, 0, 102, 21, 98]),
  R(4, 8, '4f 5b10 3f', '', '', 16, [0, 0, 100, 19, 102]),
  R(5, 5, '5b1 3f 4f', '', '', 7, [0, 0, 98, 17, 106]),
  R(3, 12, '3f 4f', '', '', 6, [0, 0, 96, 15, 110]),
  R(4, 12, '4b5 5b13 3f 4c', '4h 5s 4h 4h 4s', '', 32, [0, 0, 94, 0, 127], [[4, 24], [5, 12]]),
  R(5, 5, '5b2 3f', '', '', 6, [0, 0, 92, 0, 129]),
  R(3, 10, '3b4 5c', '3h 5h 3h 5h 3s 5h 5h 5s', '3b6 5f', 18, [0, 0, 98, 0, 123]),
  R(5, 9, '5b6 3f', '', '', 10, [0, 0, 96, 0, 125]),
  R(3, 8, '3b5 5c', '3s 5h 5s', '3b1 5b5 3f', 20, [0, 0, 88, 0, 133]),
  R(5, 9, '5f', '', '', 4, [0, 0, 90, 0, 131]),
  R(5, 12, '5b1 3b10 5c', '5h 3h 5h 3h 5h 3s 5h 5h 5h 5s', '5b6 3c', 38, [0, 0, 71, 0, 150], [[3, 11], [5, 11]], true),
  R(3, 7, '3b1 5f', '', '', 7, [0, 0, 74, 0, 147]),
  R(5, 9, '5b1 3b10 5c', '5h 3h 5s 3s', '5b1 3b15 5f', 42, [0, 0, 88, 0, 133]),
  R(3, 9, '3b1 5b9 3b21 5c', '3s 5s', '3b5 5b64 3c', 176, [0, 0, 0, 0, 221], [[3, 8], [5, 9]]),
];

/** Hands the wiki's tables give card by card (dealt three, then hits in order), by round number then seat. */
export const SHOW_HANDS = {
  1: { 1: [-1, 3, 1, 6, 2, 3, 5], 5: [-1, 5, 4] },
  3: { 3: [1, 3, 3, 7], 5: [-1, 5, 3, 3] },
  5: { 3: [5, 1, 1, 1], 4: [2, -1, 3, 4] },
  7: { 4: [4, 5, 4, 2], 5: [5, -1, 5, -1, 3] },
  10: { 2: [1, 3, 3, 2, 1], 3: [6, 5, -1, 2] },
};

export const FINAL_ELIMINATED = [[1], [2], [4], [3]];
export const FINAL_STANDINGS = [[5], [3], [4], [2], [1]];
