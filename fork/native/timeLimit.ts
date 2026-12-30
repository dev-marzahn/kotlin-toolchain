export class TimeLimit {
  constructor(readonly minutes: number) {}

  isReached(): boolean {
    const minutesSinceTheScriptStarted = performance.now() / 60_000;
    return minutesSinceTheScriptStarted >= this.minutes;
  }
}
