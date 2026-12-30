import { existsSync } from "node:fs";

const realNow = performance.now.bind(performance);
const oneDay = 24 * 60 * 60 * 1000;

performance.now = () => realNow() + (existsSync(`${process.env.TMPDIR}/../time-is-up`) ? oneDay : 0);
