;; Distances are in blocks and timers are in server ticks.
(defun safe-to-commit (health retaliation)
  (> health (* retaliation 0.45)))

(defun retreat-spacing (reach enemy-reach)
  (max 3.5 (min 6 (max (+ enemy-reach 0.8) (+ reach 0.25)))))

;; A brief withdrawal creates space; it must not become permanent refusal to fight.
(defun counterattack-window (elapsed)
  (>= (mod elapsed 120) 40))

(defun retreat-memory (distance reach enemy-reach)
  (if (>= distance (+ (retreat-spacing reach enemy-reach) 0.15)) :watch :retreat))

(defun combat-action (distance height reach projected closing lateral health-fraction
                      explosive swing swing-time front shield facing ranged
                      ready can-guard guarding committed can-dash dodge-follow-up grounded aggressive
                      health retaliation-damage enemy-delay enemy-charge
                      enemy-health damage windup recovery enemy-reach speed retreat-open
                      charge-damage charge-reach charge-ticks counterattacking)
  (let* ((reachable (and (< height 1.6) (<= distance reach)))
         (fleeing (< closing -0.09))
         (in-reach (and reachable
                        (or (not fleeing) (<= projected (+ reach 0.2)))))
         (shielded (and shield facing (<= distance (+ reach 1.35))))
         (enemy-window (* enemy-delay (max 0 (- (if aggressive 0.88 0.72) enemy-charge))))
         (fall-back (/ (max 0 (- (+ enemy-reach 0.55) projected)) (max speed 0.09)))
         (kills (>= damage enemy-health))
         (safe-exit (and retreat-open (>= enemy-window (+ windup recovery fall-back))))
         (safe-strike (or kills (> distance (+ enemy-reach 0.15))
                          safe-exit (and counterattacking (not swing)) (and (not swing) (or aggressive (= enemy-delay 0)))))
         (can-charge (and (> charge-damage 0) (>= charge-damage enemy-health)
                          (not kills) (<= distance charge-reach)
                          (> enemy-window charge-ticks))))
    (cond
      (committed :windup)
      ((or (and explosive (< distance 7))
           (and (not ready) (<= health-fraction 0.3) (< distance 4))) :retreat)
      (guarding :hold-guard)
      ((and can-guard swing front (<= swing-time 2) (<= distance 4)) :guard)
      ((and (not counterattacking) (not (safe-to-commit health retaliation-damage)))
       (if (< distance (retreat-spacing reach enemy-reach)) :retreat :watch))
      ((and (not counterattacking) (< health-fraction 0.3) (not kills) (< distance (+ enemy-reach 1.5))) :retreat)
      (shielded :flank)
      ((and (not aggressive) swing front (<= swing-time 3) (<= distance 4)) :zigzag)
      ((and ready can-charge (< height 1.6)) :charge)
      ((and ready in-reach safe-strike) :strike)
      ((and ready in-reach) :zigzag)
      ((and reachable (not ready)) (if (> (abs lateral) 0.13) :zigzag :hold))
      ((and ready can-dash grounded (< height 1.6) (< distance 4.8)
            (or fleeing dodge-follow-up)) :dash)
      ((and ready (>= enemy-delay 16) (< enemy-charge (if aggressive 0.65 0.38))
            (<= (+ (/ (max 0 (- distance reach)) (max speed 0.09)) windup)
                (+ enemy-window (if aggressive 8 2)))) :approach)
      ((and (> enemy-delay 0) (<= distance (+ enemy-reach 1.5)) (not safe-strike)) :zigzag)
      (ranged :zigzag)
      (t :approach))))

(defun guard-on-hit (attacker-matches sword staggered guarding ready dodging committed roll)
  (cond
    ((or (not attacker-matches) (not sword) staggered) :hold)
    (guarding :hold-guard)
    ((and ready (not dodging) (not committed) (< roll 0.45)) :guard)
    (t :hold)))

(defun guard-parameters ()
  (values 7 26 0.35))

(defun dodge-parameters ()
  (values 24 6 0.65 0.24 1.5))

(defun dash-parameters (wind)
  (values 60 (if wind 0.78 0.6) 0.08 1.35 4))

(defun dash-after-dodge (has-dodged elapsed)
  (and has-dodged (< elapsed 10)))

(defun lost-target-action (has-last-spot distance-squared)
  (if (and has-last-spot (> distance-squared 1)) :follow-last :scan))

(defun projectile-candidate (distance-squared nearest-squared speed-squared frontal)
  (and (< distance-squared nearest-squared) (>= speed-squared 0.16)
       (or frontal (<= distance-squared 9))))

(defun projectile-sample-delay (in-combat)
  (if in-combat 3 5))

;; Older main mod versions expose motion names without NPC rules.
(defun legacy-attack (dash thrust smash wide)
  (values
    (cond (dash 4.4) (thrust 3.4) (smash 3.1) (wide 3) (t 2.7))
    (cond ((or dash smash) 11) (thrust 9) (wide 10) (t 8))
    (cond ((or dash thrust) 12) (smash 16) (wide 13) (t 9))
    (cond (dash 18) (thrust 12) ((or smash wide) 16) (t 10))
    (* (/ pi 180) (cond ((or dash thrust smash) 0) (wide 65) (t 45)))
    (cond (dash 0.55) (thrust 0.35) (smash 0.65) (t 0))))

(defun legacy-hit (reach angle width forward lateral radius)
  (and (>= forward (- radius))
       (if (> width 0)
           (and (<= forward (+ reach radius)) (<= (abs lateral) (+ width radius)))
           (let* ((distance (sqrt (+ (* forward forward) (* lateral lateral)))))
             (and (<= distance (+ reach radius))
                  (or (<= distance radius)
                      (<= (abs (atan lateral forward))
                          (+ angle (asin (min 1 (/ radius distance)))))))))))

(defun charge-parameters ()
  (values 10 5 65))

(defun charge-response (imminent shot ticks-to-hit release-windup lethal in-reach held safe)
  (cond
    ((not safe) :evade)
    ((and imminent (not shot) lethal in-reach (< release-windup ticks-to-hit)) :release)
    (imminent :evade)
    ((and held in-reach) :release)
    (held :evade)
    (t :charge)))

(defun target-priority (health expected-damage distance reach own-health retaliation)
  (if (not (safe-to-commit own-health retaliation))
      -100
      (- 12 (/ health (max 1 expected-damage)) (* 0.7 (max 0 (- distance reach))))))
