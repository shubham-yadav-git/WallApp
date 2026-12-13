#!/bin/zsh
# Promo walkthrough on emulator-5590. Avoids Download / Save / favourite (they bump public /stats).
A=/private/tmp/claude-502/s/980100427664/scratchpad/a.sh; T=/private/tmp/claude-502/s/980100427664/scratchpad/tap.sh
top=$($A shell dumpsys activity activities | grep topResumedActivity); [[ $top == *com.sky.wallapp* ]] || { echo "WallApp not in front: $top"; exit 1; }
sw(){ $A shell input swipe $@; }
# 1. home + feed
sleep 2.5
sw 540 1800 540 900 1400; sleep 1.5
sw 540 1800 540 900 1400; sleep 1.8
sw 540 700 540 2000 250; sw 540 700 540 2000 250; sw 540 700 540 2000 250; sleep 1
# 2. category
$T text '^Nature$' 0 >/dev/null; sleep 3
sw 540 1800 540 1000 1400; sleep 2
# 3. detail + paging
$T id parent_card_layout 0 >/dev/null; sleep 3
sw 900 900 150 900 350; sleep 2.2
sw 900 900 150 900 350; sleep 2.2
$A shell input keyevent 4; sleep 1.5
# 4. search
sw 540 700 540 2000 250; sw 540 700 540 2000 250; sleep 0.8
$T id search_input >/dev/null; sleep 1
$A shell input text 'ocean'; sleep 0.6; $A shell input keyevent 66; sleep 3.5
sw 540 1800 540 1000 1400; sleep 2
# 5. back home, 4K filter
$A shell input keyevent 4; sleep 1.5
$T text '^All$' 0 >/dev/null; sleep 1.5
$T id toggle_4k >/dev/null; sleep 3.5
sw 540 1800 540 1000 1400; sleep 2.5
echo done
