//! 실행 중인 게임 메모리에서 값을 찾아 고치는 치트 (값 검색 → 좁히기 → 쓰기/고정).
//! ARM 코어로 도는 타이틀(KTF·LGT)은 게스트 메모리에서, 자바 VM으로 도는 타이틀(SK-VM·J2ME)은 힙의 정수 값에서 찾는다.

use std::collections::{BTreeMap, HashMap};

use wie_backend::{GuestMemory, HeapSlot, JavaHeap};

/// 검색 한 번에 보관하는 후보 수 상한. 0처럼 흔한 값은 메모리 대부분과 일치하므로 여기서 자르고,
/// 호스트가 더 드문 값으로 다시 찾으라고 안내한다 (search가 돌려주는 일치 수는 잘리기 전 값).
pub const MAX_CANDIDATES: usize = 1_000_000;

const CHUNK: usize = 0x10000;

/// 치트가 값을 찾고 고치는 곳: ARM 코어로 도는 타이틀(KTF·LGT)의 게스트 메모리, 또는 자바 VM으로
/// 도는 타이틀(SK-VM·J2ME)의 힙.
pub enum Target<'a> {
    Memory(&'a mut dyn GuestMemory),
    Heap(&'a dyn JavaHeap),
}

/// 자바 힙의 값 자리에 붙인 번호. 화면과 저장된 치트는 주소 대신 이 번호를 쓴다.
/// 번호는 세션 동안 바뀌지 않고(같은 자리는 같은 번호), 게임을 다시 시작하면 처음부터 다시 붙는다.
#[derive(Default)]
struct HeapSlots {
    slots: Vec<(HeapSlot, u8)>,
    numbers: HashMap<HeapSlot, u32>,
}

impl HeapSlots {
    fn number(&mut self, slot: HeapSlot, descriptor: u8) -> u32 {
        if let Some(&number) = self.numbers.get(&slot) {
            return number;
        }
        self.slots.push((slot.clone(), descriptor));
        let number = self.slots.len() as u32;
        self.numbers.insert(slot, number);

        number
    }

    fn get(&self, number: u32) -> Option<&(HeapSlot, u8)> {
        self.slots.get((number as usize).checked_sub(1)?)
    }
}

#[derive(Default)]
pub struct Cheats {
    /// 현재 검색의 후보 (주소, 폭) — 주소·폭 순으로 정렬. 자동 검색이면 한 주소에 폭이 여럿일 수 있다.
    candidates: Vec<(u32, usize)>,
    /// 자동 검색(폭을 정하지 않음): 값이 들어가는 폭의 후보만 남긴다
    auto: bool,
    /// 고정 중인 주소 → (폭, 값). 매 tick 전에 다시 써 넣는다.
    frozen: BTreeMap<u32, (usize, u32)>,
    slots: HeapSlots,
}

fn sanitize_width(width: usize) -> usize {
    if matches!(width, 1 | 2) { width } else { 4 }
}

/// 값이 `width`바이트에 들어가는지 (부호 없는 수로든 음수로든)
fn fits(value: u32, width: usize) -> bool {
    if width >= 4 {
        return true;
    }
    let limit = 1i64 << (8 * width);
    let signed = i64::from(value as i32);

    i64::from(value) < limit || (-limit / 2..0).contains(&signed)
}

fn mask(value: u32, width: usize) -> u32 {
    match width {
        1 => value & 0xff,
        2 => value & 0xffff,
        _ => value,
    }
}

/// 검색 폭에 맞는 자바 값 타입: 4바이트는 int·long, 2바이트는 short·char, 1바이트는 byte·boolean
fn descriptor_width(descriptor: u8) -> usize {
    match descriptor {
        b'Z' | b'B' => 1,
        b'C' | b'S' => 2,
        _ => 4,
    }
}

/// 화면의 값(폭만큼의 비트)을 자바 정수로: 부호 있는 수로 읽는다
fn signed(value: u32, width: usize) -> i64 {
    match width {
        1 => i64::from(value as u8 as i8),
        2 => i64::from(value as u16 as i16),
        _ => i64::from(value as i32),
    }
}

impl Cheats {
    /// 새 검색: 값이 `value`인 자리를 모두 찾는다. `width`가 1·2·4면 그 폭만, 0이면 값이 들어가는 폭을
    /// 모두(자동) 본다. 게스트 메모리는 게임 데이터 영역의 정렬된 위치를, 자바 힙은 그 폭의 타입인
    /// 필드·배열 원소를 본다. 일치한 자리 수를 반환한다 (MAX_CANDIDATES를 넘으면 앞쪽만 보관).
    pub fn search(&mut self, target: Target, value: u32, width: usize) -> u64 {
        self.auto = width == 0;
        let widths = if self.auto {
            [1, 2, 4].into_iter().filter(|&width| fits(value, width)).collect::<Vec<_>>()
        } else {
            vec![sanitize_width(width)]
        };
        self.candidates.clear();

        let matches = match target {
            Target::Memory(memory) => widths.iter().map(|&width| self.search_memory(memory, mask(value, width), width)).sum(),
            Target::Heap(heap) => {
                let mut matches = 0u64;
                let mut found = Vec::new();
                let _ = heap.visit_integers(&mut |slot, descriptor, slot_value| {
                    let width = descriptor_width(descriptor);
                    if widths.contains(&width) && mask(slot_value as u32, width) == mask(value, width) {
                        matches += 1;
                        if found.len() < MAX_CANDIDATES {
                            found.push((slot, descriptor));
                        }
                    }
                });
                self.candidates = found
                    .into_iter()
                    .map(|(slot, descriptor)| (self.slots.number(slot, descriptor), descriptor_width(descriptor)))
                    .collect();

                matches
            }
        };
        self.candidates.sort_unstable();

        if matches > self.candidates.len() as u64 {
            matches
        } else {
            self.address_count()
        }
    }

    /// 후보가 가리키는 주소 수 (한 주소의 여러 폭은 하나로 센다)
    fn address_count(&self) -> u64 {
        self.candidates.chunk_by(|a, b| a.0 == b.0).count() as u64
    }

    fn search_memory(&mut self, memory: &dyn GuestMemory, value: u32, width: usize) -> u64 {
        let needle = value.to_le_bytes();
        let needle = &needle[..width];

        let mut matches = 0u64;
        let mut buffer = vec![0u8; CHUNK];
        for range in memory.data_ranges().unwrap_or_default() {
            let mut address = range.start.next_multiple_of(width as u32);
            while address < range.end {
                let length = ((range.end - address) as usize).min(CHUNK) / width * width;
                if length == 0 || memory.read_bytes(address, &mut buffer[..length]).is_err() {
                    break;
                }
                for (index, value) in buffer[..length].chunks_exact(width).enumerate() {
                    if value == needle {
                        matches += 1;
                        if self.candidates.len() < MAX_CANDIDATES {
                            self.candidates.push((address + (index * width) as u32, width));
                        }
                    }
                }
                address += length as u32;
            }
        }

        matches
    }

    /// 좁히기: 직전 검색의 후보 중 지금 값이 `value`인 것만 남긴다. 남은 주소 수를 반환한다.
    pub fn refine(&mut self, target: Target, value: u32) -> u64 {
        let values = self.read_many(&target, &self.candidates);
        let auto = self.auto;
        let mut values = values.into_iter();
        self.candidates
            .retain(|&(_, width)| values.next().flatten() == Some(mask(value, width)) && (!auto || fits(value, width)));

        self.address_count()
    }

    /// 후보 앞쪽 `limit`개 주소의 (주소, 폭, 현재 값). 한 주소에 폭이 여럿 남아 있으면 가장 작은 폭 —
    /// 쓸 때 옆 바이트를 건드리지 않는다.
    pub fn results(&self, target: Target, limit: usize) -> Vec<(u32, usize, u32)> {
        let candidates = self
            .candidates
            .chunk_by(|a, b| a.0 == b.0)
            .take(limit)
            .map(|same| same[0])
            .collect::<Vec<_>>();
        let values = self.read_many(&target, &candidates);

        candidates
            .into_iter()
            .zip(values)
            .filter_map(|((address, width), value)| Some((address, width, value?)))
            .collect()
    }

    fn read_many(&self, target: &Target, candidates: &[(u32, usize)]) -> Vec<Option<u32>> {
        match target {
            Target::Memory(memory) => candidates
                .iter()
                .map(|&(address, width)| read_memory(&**memory, address, width))
                .collect(),
            Target::Heap(heap) => {
                let slots = candidates
                    .iter()
                    .map(|&(number, _)| self.slots.get(number).map(|(slot, _)| slot.clone()))
                    .collect::<Vec<_>>();
                let known = slots.iter().flatten().cloned().collect::<Vec<_>>();
                let mut values = heap.get_integers(&known).unwrap_or_else(|_| vec![None; known.len()]).into_iter();

                slots
                    .iter()
                    .zip(candidates)
                    .map(|(slot, &(_, width))| slot.as_ref().and_then(|_| values.next().flatten()).map(|value| mask(value as u32, width)))
                    .collect()
            }
        }
    }

    pub fn read(&self, target: Target, address: u32, width: usize) -> Option<u32> {
        self.read_many(&target, &[(address, sanitize_width(width))]).remove(0)
    }

    pub fn write(&self, target: Target, address: u32, width: usize, value: u32) -> bool {
        let width = sanitize_width(width);
        match target {
            Target::Memory(memory) => memory.write_bytes(address, &value.to_le_bytes()[..width]).is_ok(),
            Target::Heap(heap) => {
                let Some((slot, _)) = self.slots.get(address) else { return false };
                heap.put_integer(slot, signed(value, width)).unwrap_or(false)
            }
        }
    }

    /// 값을 쓰고, 풀 때까지 매 tick 다시 써서 고정한다. 쓸 수 없는 주소면 false.
    pub fn freeze(&mut self, target: Target, address: u32, width: usize, value: u32) -> bool {
        if !self.write(target, address, width, value) {
            return false;
        }
        self.frozen.insert(address, (width, value));

        true
    }

    pub fn unfreeze(&mut self, address: u32) {
        self.frozen.remove(&address);
    }

    pub fn has_frozen(&self) -> bool {
        !self.frozen.is_empty()
    }

    /// 고정 중인 값을 다시 써 넣는다.
    pub fn apply(&self, mut target: Target) {
        for (&address, &(width, value)) in &self.frozen {
            let target = match &mut target {
                Target::Memory(memory) => Target::Memory(&mut **memory),
                Target::Heap(heap) => Target::Heap(*heap),
            };
            self.write(target, address, width, value);
        }
    }
}

fn read_memory(memory: &dyn GuestMemory, address: u32, width: usize) -> Option<u32> {
    let mut bytes = [0u8; 4];
    memory.read_bytes(address, &mut bytes[..width]).ok()?;

    Some(u32::from_le_bytes(bytes))
}

#[cfg(test)]
mod tests {
    use std::ops::Range;

    use wie_util::{ByteRead, ByteWrite, Result, WieError};

    use super::*;

    /// 0x1000에서 시작하는 메모리 한 덩어리. `ranges`만 게임 데이터로 알린다.
    struct TestMemory {
        bytes: Vec<u8>,
        ranges: Vec<Range<u32>>,
    }

    const BASE: u32 = 0x1000;

    impl TestMemory {
        fn slice(&self, address: u32, length: usize) -> Result<Range<usize>> {
            let start = address.checked_sub(BASE).ok_or(WieError::InvalidMemoryAccess(address))? as usize;
            if start + length > self.bytes.len() {
                return Err(WieError::InvalidMemoryAccess(address));
            }
            Ok(start..start + length)
        }
    }

    impl ByteRead for TestMemory {
        fn read_bytes(&self, address: u32, result: &mut [u8]) -> Result<usize> {
            let range = self.slice(address, result.len())?;
            result.copy_from_slice(&self.bytes[range]);
            Ok(result.len())
        }
    }

    impl ByteWrite for TestMemory {
        fn write_bytes(&mut self, address: u32, data: &[u8]) -> Result<()> {
            let range = self.slice(address, data.len())?;
            self.bytes[range].copy_from_slice(data);
            Ok(())
        }
    }

    impl GuestMemory for TestMemory {
        fn data_ranges(&self) -> Result<Vec<Range<u32>>> {
            Ok(self.ranges.clone())
        }
    }

    #[test]
    fn search_refine_write_and_freeze() {
        // 청크 경계(0x10000)를 넘는 영역 하나와 정렬이 어긋난 영역 하나
        let mut memory = TestMemory {
            bytes: vec![0; 0x20000],
            ranges: vec![BASE..BASE + 0x18000, BASE + 0x18002..BASE + 0x18100],
        };
        let mut cheats = Cheats::default();
        let (gold, decoy, far, outside) = (BASE + 0x40, BASE + 0x80, BASE + 0x17ffc, BASE + 0x19000);
        for address in [gold, decoy, far, outside] {
            assert!(cheats.write(Target::Memory(&mut memory), address, 4, 1234));
        }
        // 정렬이 어긋난 위치의 같은 바이트열은 4바이트 검색에 잡히지 않는다
        assert!(cheats.write(Target::Memory(&mut memory), BASE + 0x102, 4, 1234));

        assert_eq!(cheats.search(Target::Memory(&mut memory), 1234, 4), 3);
        assert_eq!(
            cheats.results(Target::Memory(&mut memory), 10),
            [(gold, 4, 1234), (decoy, 4, 1234), (far, 4, 1234)]
        );
        assert_eq!(cheats.results(Target::Memory(&mut memory), 2).len(), 2);

        // 게임이 값을 바꾼 뒤 좁히기
        cheats.write(Target::Memory(&mut memory), gold, 4, 1200);
        assert_eq!(cheats.refine(Target::Memory(&mut memory), 1200), 1);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(gold, 4, 1200)]);

        // 고정: 게임이 덮어써도 apply가 되돌린다
        assert!(cheats.freeze(Target::Memory(&mut memory), gold, 4, 9999));
        cheats.write(Target::Memory(&mut memory), gold, 4, 5);
        cheats.apply(Target::Memory(&mut memory));
        assert_eq!(cheats.read(Target::Memory(&mut memory), gold, 4), Some(9999));
        cheats.unfreeze(gold);
        assert!(!cheats.has_frozen());

        // 매핑되지 않은 주소
        assert!(!cheats.freeze(Target::Memory(&mut memory), 0x10, 4, 1));
        assert_eq!(cheats.read(Target::Memory(&mut memory), 0x10, 4), None);

        // 1·2바이트 폭은 값의 하위 바이트만 본다
        cheats.write(Target::Memory(&mut memory), BASE + 0x200, 2, 0x1_00ff);
        assert_eq!(cheats.read(Target::Memory(&mut memory), BASE + 0x200, 2), Some(0xff));
        assert_eq!(cheats.search(Target::Memory(&mut memory), 0x1_00ff, 2), 1);
        assert_eq!(cheats.search(Target::Memory(&mut memory), 0xff, 1), 1);
    }

    #[test]
    fn automatic_width() {
        let mut memory = TestMemory {
            bytes: vec![0; 0x100],
            ranges: vec![BASE..BASE + 0x80, BASE + 0x80..BASE + 0x100],
        };
        let mut cheats = Cheats::default();
        // 1바이트 7(옆 바이트가 차 있어 더 넓은 폭으로는 7이 아님)과 4바이트 7
        let (small, wide) = (BASE + 0x11, BASE + 0x40);
        cheats.write(Target::Memory(&mut memory), BASE + 0x10, 4, 0x0909_0709);
        cheats.write(Target::Memory(&mut memory), wide, 4, 7);

        // 한 주소는 한 번만 세고, 결과는 가장 작은 폭으로 보인다
        assert_eq!(cheats.search(Target::Memory(&mut memory), 7, 0), 2);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(small, 1, 7), (wide, 1, 7)]);

        // 값이 커지면 그 값이 들어가는 폭만 남는다: 300은 1바이트에 들어가지 않는다
        cheats.write(Target::Memory(&mut memory), wide, 4, 300);
        assert_eq!(cheats.refine(Target::Memory(&mut memory), 300), 1);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(wide, 2, 300)]);
        cheats.write(Target::Memory(&mut memory), wide, 4, 70_000);
        assert_eq!(cheats.refine(Target::Memory(&mut memory), 70_000), 1);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(wide, 4, 70_000)]);

        // 음수는 그 폭의 부호 있는 범위에 들어가면 찾는다: 2바이트 -2는 아래 바이트도 -2라 1바이트로 보인다
        cheats.write(Target::Memory(&mut memory), BASE + 0x80, 2, 0xfffe);
        assert_eq!(cheats.search(Target::Memory(&mut memory), (-2i32) as u32, 0), 1);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(BASE + 0x80, 1, 0xfe)]);
        cheats.write(Target::Memory(&mut memory), BASE + 0x80, 2, 0xff00);
        assert_eq!(cheats.refine(Target::Memory(&mut memory), (-256i32) as u32), 1);
        assert_eq!(cheats.results(Target::Memory(&mut memory), 10), [(BASE + 0x80, 2, 0xff00)]);
    }

    /// 정수 자리 몇 개를 가진 자바 힙. 자리가 사라진 경우를 흉내 내려고 지울 수 있다.
    struct TestHeap {
        values: std::cell::RefCell<BTreeMap<HeapSlot, (u8, i64)>>,
    }

    impl JavaHeap for TestHeap {
        fn visit_integers(&self, visit: &mut dyn FnMut(HeapSlot, u8, i64)) -> Result<()> {
            for (slot, &(descriptor, value)) in self.values.borrow().iter() {
                visit(slot.clone(), descriptor, value);
            }
            Ok(())
        }

        fn get_integers(&self, slots: &[HeapSlot]) -> Result<Vec<Option<i64>>> {
            Ok(slots.iter().map(|slot| self.values.borrow().get(slot).map(|&(_, value)| value)).collect())
        }

        fn put_integer(&self, slot: &HeapSlot, value: i64) -> Result<bool> {
            Ok(self.values.borrow_mut().get_mut(slot).map(|entry| entry.1 = value).is_some())
        }
    }

    #[test]
    fn java_heap_values() {
        let score = HeapSlot::Static {
            class: "Game".into(),
            index: 0,
        };
        let lives = HeapSlot::Object { identity: 0x100, index: 2 };
        let level = HeapSlot::Object { identity: 0x200, index: 7 };
        let heap = TestHeap {
            values: std::cell::RefCell::new(BTreeMap::from([
                (score.clone(), (b'I', 500)),
                (lives.clone(), (b'B', 3)),
                (level.clone(), (b'I', 3)),
                (HeapSlot::Object { identity: 0x300, index: 0 }, (b'J', 500)),
            ])),
        };
        let mut cheats = Cheats::default();

        // 4바이트 검색은 int·long, 1바이트 검색은 byte·boolean만 본다
        assert_eq!(cheats.search(Target::Heap(&heap), 500, 4), 2);
        assert_eq!(cheats.search(Target::Heap(&heap), 3, 1), 1);
        let results = cheats.results(Target::Heap(&heap), 10);
        assert_eq!(results.len(), 1);
        let lives_number = results[0].0;

        // 같은 자리는 다시 찾아도 같은 번호. 자동 검색은 값이 들어가는 모든 타입을 본다
        assert_eq!(cheats.search(Target::Heap(&heap), 3, 0), 2);
        assert!(cheats.results(Target::Heap(&heap), 10).contains(&(lives_number, 1, 3)));
        assert_eq!(cheats.search(Target::Heap(&heap), 500, 0), 2);

        // 쓰기는 부호 있는 값으로: 0xff는 byte -1
        assert!(cheats.write(Target::Heap(&heap), lives_number, 1, 0xff));
        assert_eq!(heap.values.borrow()[&lives].1, -1);
        assert_eq!(cheats.read(Target::Heap(&heap), lives_number, 1), Some(0xff));

        // 좁히기와 고정
        cheats.search(Target::Heap(&heap), 500, 4);
        heap.values.borrow_mut().get_mut(&score).unwrap().1 = 450;
        assert_eq!(cheats.refine(Target::Heap(&heap), 450), 1);
        let score_number = cheats.results(Target::Heap(&heap), 10)[0].0;
        assert!(cheats.freeze(Target::Heap(&heap), score_number, 4, 9999));
        heap.values.borrow_mut().get_mut(&score).unwrap().1 = 1;
        cheats.apply(Target::Heap(&heap));
        assert_eq!(heap.values.borrow()[&score].1, 9999);

        // 객체가 사라진 자리와 붙인 적 없는 번호
        heap.values.borrow_mut().remove(&lives);
        assert_eq!(cheats.read(Target::Heap(&heap), lives_number, 1), None);
        assert!(!cheats.write(Target::Heap(&heap), lives_number, 1, 1));
        assert_eq!(cheats.read(Target::Heap(&heap), 0, 4), None);
        assert_eq!(cheats.read(Target::Heap(&heap), 1000, 4), None);
    }
}
