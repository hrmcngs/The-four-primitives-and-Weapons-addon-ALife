;; Distances are in blocks and timers are in server ticks.
(defun combat-action (distance height reach projected closing lateral health-fraction
                      explosive swing swing-time front shield facing ranged
                      ready can-guard guarding committed can-dash dodge-follow-up grounded)
  (let* ((reachable (and (< height 1.6) (<= distance reach)))
         (fleeing (< closing -0.09))
         (in-reach (and reachable
                        (or (not fleeing) (<= projected (+ reach 0.2)))))
         (shielded (and shield facing (<= distance (+ reach 1.35)))))
    (cond
      ((or (and explosive (< distance 7))
           (and (not ready) (<= health-fraction 0.3) (< distance 4))) :retreat)
      (committed :windup)
      (guarding :hold-guard)
      ((and can-guard swing front (<= swing-time 2) (<= distance 4)) :guard)
      (shielded :flank)
      ((and ready in-reach) :strike)
      ((and reachable (not ready)) (if (> (abs lateral) 0.13) :zigzag :hold))
      ((and ready can-dash grounded (< height 1.6) (< distance 4.8)
            (or fleeing dodge-follow-up)) :dash)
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
