// sync 작업의 concurrency 묶음 이름을 정해 작업 출력(group)으로 넘긴다 (#377). 규칙은 rules.mjs의 concurrencyGroup에 있다
import { appendFile, readFile } from "node:fs/promises";

import { concurrencyGroup } from "./rules.mjs";

const env = process.env;
const event = JSON.parse(await readFile(env.GITHUB_EVENT_PATH, "utf8"));
const group = concurrencyGroup(env.GITHUB_EVENT_NAME, event);
await appendFile(env.GITHUB_OUTPUT, `group=${group}\n`);
console.log(`묶음: ${group}`);
