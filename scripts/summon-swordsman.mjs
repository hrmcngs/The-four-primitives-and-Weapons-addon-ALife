import { createInterface } from 'node:readline';
import { stdin, stdout, stderr } from 'node:process';

export const summonCommand = {
  name: 'summon-swordsman',
  description: '放浪剣士の召喚コマンドを生成',
  options: ['--help', '--style']
};

const styles = new Map([
  ['1', 'aggressive'],
  ['2', 'cautious'],
  ['3', 'random'],
  ['aggressive', 'aggressive'],
  ['cautious', 'cautious'],
  ['random', 'random']
]);

export async function summonSwordsman(args, modId) {
  if (args.length === 1 && ['--help', '-h'].includes(args[0])) {
    stdout.write('使い方: ./maw summon-swordsman [--style aggressive|cautious|random]\n');
    return 0;
  }
  if (args.length && (args.length !== 2 || args[0] !== '--style')) {
    stderr.write('使い方: ./maw summon-swordsman [--style aggressive|cautious|random]\n');
    return 1;
  }

  let style = styles.get(args[1]);
  if (!args.length) {
    stderr.write('戦闘スタイルを選んでください。\n  1. 積極型\n  2. 慎重型\n  3. ランダム\n> ');
    const terminal = createInterface({ input: stdin, output: stderr, terminal: Boolean(stdin.isTTY && stderr.isTTY) });
    try {
      for await (const line of terminal) {
        style = styles.get(line.trim());
        if (style) break;
        stderr.write('1、2、3 のいずれかを入力してください。\n> ');
      }
    } finally {
      terminal.close();
    }
  }
  if (!style) {
    stderr.write('戦闘スタイルを指定できませんでした。\n');
    return 1;
  }

  const nbt = style === 'random' ? '' : ` {CombatStyle:"${style}"}`;
  stdout.write(`/summon ${modId}:wandering_swordsman ~ ~ ~${nbt}\n`);
  return 0;
}
