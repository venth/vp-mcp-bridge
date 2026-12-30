package modeldiff

import (
	"bytes"
	"encoding/json"
	"fmt"
	"sort"
	"strconv"
)

func diffArtifacts(before, after *Artifacts, mode CompareMode) []DiffChange {
	if before.IsEmpty() && after.IsEmpty() {
		return nil
	}
	var bArt, aArt Artifacts
	if before != nil {
		bArt = *before
	}
	if after != nil {
		aArt = *after
	}

	var changes []DiffChange
	changes = append(changes, diffDecisionTables(bArt.DecisionTables, aArt.DecisionTables, mode)...)
	changes = append(changes, diffUseCaseFlowArtifacts(bArt.UseCaseFlows, aArt.UseCaseFlows)...)
	changes = append(changes, diffBusinessRuleArtifacts(bArt.BusinessRules, aArt.BusinessRules)...)
	changes = append(changes, diffExtraArtifacts(bArt.Extra, aArt.Extra)...)
	return changes
}

func diffDecisionTables(before, after []DecisionTable, mode CompareMode) []DiffChange {
	bMatched := make([]bool, len(before))
	aMatched := make([]bool, len(after))
	type dtPair struct{ bi, ai int }
	var pairs []dtPair

	if mode == ModeProject {
		aByVpID := make(map[string]int, len(after))
		for j, dt := range after {
			if dt.VpID != "" {
				aByVpID[dt.VpID] = j
			}
		}
		for i, dt := range before {
			if dt.VpID != "" {
				if j, ok := aByVpID[dt.VpID]; ok && !aMatched[j] {
					bMatched[i] = true
					aMatched[j] = true
					pairs = append(pairs, dtPair{i, j})
				}
			}
		}
	}

	aByKey := make(map[string]int, len(after))
	for j, dt := range after {
		if !aMatched[j] {
			aByKey[dt.Key] = j
		}
	}
	for i, dt := range before {
		if bMatched[i] {
			continue
		}
		if j, ok := aByKey[dt.Key]; ok && !aMatched[j] {
			bMatched[i] = true
			aMatched[j] = true
			pairs = append(pairs, dtPair{i, j})
		}
	}

	var changes []DiffChange
	const section = "artifacts.decisionTables"
	for _, p := range pairs {
		b, a := before[p.bi], after[p.ai]
		ek := a.Key
		if b.Name != a.Name {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: ek, Kind: ChangeRenamed,
				FieldPath: "name", Before: b.Name, After: a.Name,
			})
		}
		if b.DiagramKey != a.DiagramKey {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: ek, Kind: ChangeModified,
				FieldPath: "diagramKey", Before: b.DiagramKey, After: a.DiagramKey,
			})
		}
		changes = append(changes, diffDecisionTableEntries(section, ek, "conditions", b.Conditions, a.Conditions)...)
		changes = append(changes, diffDecisionTableEntries(section, ek, "actions", b.Actions, a.Actions)...)
		changes = append(changes, diffDecisionTableRules(section, ek, b.Rules, a.Rules)...)
	}

	for i, b := range before {
		if !bMatched[i] {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: b.Key, Kind: ChangeRemoved, Before: b.Name,
			})
		}
	}
	for j, a := range after {
		if !aMatched[j] {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: a.Key, Kind: ChangeAdded, After: a.Name,
			})
		}
	}
	return changes
}

func diffDecisionTableEntries(section, entityKey, field string, before, after []DecisionTableEntry) []DiffChange {
	var changes []DiffChange
	maxLen := len(before)
	if len(after) > maxLen {
		maxLen = len(after)
	}
	for i := 0; i < maxLen; i++ {
		fp := fmt.Sprintf("%s[%d]", field, i)
		if i >= len(before) {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeAdded,
				FieldPath: fp, After: after[i].Name,
			})
			continue
		}
		if i >= len(after) {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeRemoved,
				FieldPath: fp, Before: before[i].Name,
			})
			continue
		}
		b, a := before[i], after[i]
		if b.Index != a.Index {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".index", Before: strconv.Itoa(b.Index), After: strconv.Itoa(a.Index),
			})
		}
		if b.Name != a.Name {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".name", Before: b.Name, After: a.Name,
			})
		}
		if b.Description != a.Description {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".description", Before: b.Description, After: a.Description,
			})
		}
		if b.Filter != a.Filter {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".filter", Before: b.Filter, After: a.Filter,
			})
		}
	}
	return changes
}

func diffDecisionTableRules(section, entityKey string, before, after []DecisionTableRule) []DiffChange {
	var changes []DiffChange
	maxLen := len(before)
	if len(after) > maxLen {
		maxLen = len(after)
	}
	for i := 0; i < maxLen; i++ {
		fp := fmt.Sprintf("rules[%d]", i)
		if i >= len(before) {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeAdded,
				FieldPath: fp, After: after[i].Name,
			})
			continue
		}
		if i >= len(after) {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeRemoved,
				FieldPath: fp, Before: before[i].Name,
			})
			continue
		}
		b, a := before[i], after[i]
		if b.Index != a.Index {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".index", Before: strconv.Itoa(b.Index), After: strconv.Itoa(a.Index),
			})
		}
		if b.Name != a.Name {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".name", Before: b.Name, After: a.Name,
			})
		}
		if b.Description != a.Description {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: fp + ".description", Before: b.Description, After: a.Description,
			})
		}
		changes = append(changes, diffDecisionTableCells(section, entityKey, fp+".conditionValues", b.ConditionValues, a.ConditionValues)...)
		changes = append(changes, diffDecisionTableCells(section, entityKey, fp+".actionValues", b.ActionValues, a.ActionValues)...)
	}
	return changes
}

func diffDecisionTableCells(section, entityKey, field string, before, after map[string]DecisionTableCell) []DiffChange {
	keySet := make(map[string]bool, len(before)+len(after))
	for k := range before {
		keySet[k] = true
	}
	for k := range after {
		keySet[k] = true
	}
	keys := make([]string, 0, len(keySet))
	for k := range keySet {
		keys = append(keys, k)
	}
	sort.Strings(keys)

	var changes []DiffChange
	for _, k := range keys {
		b, okB := before[k]
		a, okA := after[k]
		cp := fmt.Sprintf("%s[%s]", field, k)
		if !okB {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeAdded,
				FieldPath: cp, After: a.Value,
			})
			continue
		}
		if !okA {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeRemoved,
				FieldPath: cp, Before: b.Value,
			})
			continue
		}
		if b.Value != a.Value {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: cp + ".value", Before: b.Value, After: a.Value,
			})
		}
		if b.Description != a.Description {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: entityKey, Kind: ChangeModified,
				FieldPath: cp + ".description", Before: b.Description, After: a.Description,
			})
		}
	}
	return changes
}

func diffUseCaseFlowArtifacts(before, after []UseCaseFlowArtifact) []DiffChange {
	bMap := make(map[string]UseCaseFlowArtifact, len(before))
	for _, x := range before {
		x.VpID = ""
		bMap[x.Key] = x
	}
	aMap := make(map[string]UseCaseFlowArtifact, len(after))
	for _, x := range after {
		x.VpID = ""
		aMap[x.Key] = x
	}
	return diffKeyedJSONArtifacts("artifacts.useCaseFlows", bMap, aMap)
}

func diffBusinessRuleArtifacts(before, after []BusinessRuleArtifact) []DiffChange {
	bMap := make(map[string]BusinessRuleArtifact, len(before))
	for _, x := range before {
		x.VpID = ""
		bMap[x.Key] = x
	}
	aMap := make(map[string]BusinessRuleArtifact, len(after))
	for _, x := range after {
		x.VpID = ""
		aMap[x.Key] = x
	}
	return diffKeyedJSONArtifacts("artifacts.businessRules", bMap, aMap)
}

func diffKeyedJSONArtifacts[T any](section string, bMap, aMap map[string]T) []DiffChange {
	keySet := make(map[string]bool, len(bMap)+len(aMap))
	for k := range bMap {
		keySet[k] = true
	}
	for k := range aMap {
		keySet[k] = true
	}
	keys := make([]string, 0, len(keySet))
	for k := range keySet {
		keys = append(keys, k)
	}
	sort.Strings(keys)

	var changes []DiffChange
	for _, k := range keys {
		b, okB := bMap[k]
		a, okA := aMap[k]
		if !okB {
			changes = append(changes, DiffChange{Section: section, EntityKey: k, Kind: ChangeAdded})
		} else if !okA {
			changes = append(changes, DiffChange{Section: section, EntityKey: k, Kind: ChangeRemoved})
		} else if !canonicalJSONEqual(b, a) {
			bb, _ := json.Marshal(b)
			ab, _ := json.Marshal(a)
			cb, _ := canonicalizeRawJSON(bb)
			ca, _ := canonicalizeRawJSON(ab)
			changes = append(changes, DiffChange{
				Section: section, EntityKey: k, Kind: ChangeModified,
				Before: string(cb), After: string(ca),
			})
		}
	}
	return changes
}

func diffExtraArtifacts(before, after map[string]json.RawMessage) []DiffChange {
	keySet := make(map[string]bool, len(before)+len(after))
	for k := range before {
		keySet[k] = true
	}
	for k := range after {
		keySet[k] = true
	}
	keys := make([]string, 0, len(keySet))
	for k := range keySet {
		keys = append(keys, k)
	}
	sort.Strings(keys)

	var changes []DiffChange
	for _, k := range keys {
		b, okB := before[k]
		a, okA := after[k]
		const section = "artifacts.extra"
		if !okB {
			ca, _ := canonicalizeRawJSON(a)
			changes = append(changes, DiffChange{Section: section, EntityKey: k, Kind: ChangeAdded, After: string(ca)})
			continue
		}
		if !okA {
			cb, _ := canonicalizeRawJSON(b)
			changes = append(changes, DiffChange{Section: section, EntityKey: k, Kind: ChangeRemoved, Before: string(cb)})
			continue
		}
		cb, errB := canonicalizeRawJSON(b)
		ca, errA := canonicalizeRawJSON(a)
		if errB != nil || errA != nil || !bytes.Equal(cb, ca) {
			changes = append(changes, DiffChange{
				Section: section, EntityKey: k, Kind: ChangeModified,
				Before: string(cb), After: string(ca),
			})
		}
	}
	return changes
}
